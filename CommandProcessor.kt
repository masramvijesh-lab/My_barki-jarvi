package com.jarvis.personalassistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Offline, rule-based command interpreter with an optional free Gemini fallback. */
class CommandProcessor(private val context: Context) {

    private var torchOn = false

    private val replyRegex = Regex(
        """^(?:reply|respond|answer)\s*(?:to\s+(?:him|her|them|it|this|that)\b\s*)?(?:(?:saying|with)\b\s*)?(.*)$"""
    )

    fun process(raw: String, reply: (String) -> Unit) {
        val t = raw.trim().lowercase(Locale.getDefault())
            .removePrefix("jarvis").trim().trimStart(',', ' ')
            .removePrefix("please").trim()

        when {
            t.isEmpty() -> reply("Yes? I'm listening.")
            t == "help" || t.contains("what can you do") -> reply(HELP)
            t.startsWith("reply") || t.startsWith("respond") -> reply(handleReply(t))
            t.startsWith("open ") || t.startsWith("launch ") -> reply(openApp(t.substringAfter(' ')))
            t.startsWith("call ") || t.startsWith("dial ") -> reply(call(t.substringAfter(' ').trim()))
            t.contains("timer") -> reply(setTimer(t))
            t.contains("flashlight") || t.contains("torch") -> reply(flashlight(t))
            t.contains("battery") -> reply(batteryStatus())
            t.contains("volume") -> reply(volume(t))
            t.startsWith("play ") && t.contains("youtube") -> reply(youtube(t))
            t.startsWith("search ") || t.startsWith("google ") -> reply(webSearch(t))
            t.contains("wifi") || t.contains("wi-fi") || t.contains("bluetooth") ||
                t.contains("brightness") || t.contains("airplane") || t.contains("settings") -> reply(openSettings(t))
            t.contains("what time") || t == "time" || t.contains("the time") -> reply(
                "It is " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date()) + "."
            )
            t.contains("date") || t.contains("what day") -> reply(
                "Today is " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date()) + "."
            )
            t.contains("message") && (t.contains("read") || t.contains("any") || t.contains("last") || t.contains("new")) ->
                reply(readLatest())
            t.contains("suggest") && t.contains("repl") -> suggestReply(reply)
            else -> askAi(raw.trim(), reply)
        }
    }

    // ---------- Apps ----------

    private fun openApp(nameRaw: String): String {
        val name = nameRaw.trim().removeSuffix(" app").trim()
        if (name.isEmpty()) return "Which app should I open?"
        val app = AppLauncher.find(context, name) ?: return "I couldn't find an app called $name."
        return if (AppLauncher.launch(context, app)) "Opening ${app.label}." else "I couldn't open ${app.label}."
    }

    // ---------- Calls ----------

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun call(target: String): String {
        if (target.isEmpty()) return "Who should I call?"
        val isNumber = target.all { it.isDigit() || it == ' ' || it == '+' || it == '-' }
        val number: String = if (isNumber) {
            target.filter { it.isDigit() || it == '+' }
        } else {
            if (!granted(Manifest.permission.READ_CONTACTS)) {
                return "I need contacts permission to find $target. You can grant it in app settings."
            }
            findNumber(target) ?: return "I couldn't find $target in your contacts."
        }
        val action = if (granted(Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val ok = startIntent(Intent(action, Uri.parse("tel:" + Uri.encode(number))))
        return if (ok) "Calling $target." else "I couldn't start the call."
    }

    private fun findNumber(name: String): String? {
        val phone = ContactsContract.CommonDataKinds.Phone
        val cursor = context.contentResolver.query(
            phone.CONTENT_URI,
            arrayOf(phone.NUMBER),
            "${phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$name%"),
            null
        )
        cursor?.use {
            if (it.moveToFirst()) return it.getString(0)
        }
        return null
    }

    // ---------- Device controls ----------

    private fun setTimer(t: String): String {
        val m = Regex("""(\d+)\s*(second|sec|minute|min|hour|hr)""").find(t)
            ?: return "For how long? Say something like, set a timer for 5 minutes."
        val n = m.groupValues[1].toInt()
        val unit = m.groupValues[2]
        val seconds = n * when {
            unit.startsWith("h") -> 3600
            unit.startsWith("m") -> 60
            else -> 1
        }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return if (startIntent(intent)) "Timer set for $n ${m.groupValues[2]}s." else "I couldn't set the timer."
    }

    private fun flashlight(t: String): String {
        val on = when {
            Regex("""\boff\b""").containsMatchIn(t) || t.contains("disable") -> false
            Regex("""\bon\b""").containsMatchIn(t) || t.contains("enable") -> true
            else -> !torchOn
        }
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        return try {
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "This phone has no flashlight."
            cm.setTorchMode(id, on)
            torchOn = on
            if (on) "Flashlight on." else "Flashlight off."
        } catch (e: Exception) {
            "I couldn't control the flashlight."
        }
    }

    private fun batteryStatus(): String {
        val pct = SystemInfo.batteryPercent(context)
        if (pct < 0) return "I can't read the battery level."
        return "Battery is at $pct percent" + if (SystemInfo.isCharging(context)) ", charging." else "."
    }

    private fun volume(t: String): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val direction = when {
            t.contains("mute") -> AudioManager.ADJUST_MUTE
            t.contains("up") || t.contains("increase") || t.contains("raise") || t.contains("louder") ->
                AudioManager.ADJUST_RAISE
            t.contains("down") || t.contains("decrease") || t.contains("lower") || t.contains("reduce") ->
                AudioManager.ADJUST_LOWER
            else -> return "Say volume up, volume down or mute."
        }
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return "Done."
    }

    private fun openSettings(t: String): String {
        val action = when {
            t.contains("wifi") || t.contains("wi-fi") -> Settings.ACTION_WIFI_SETTINGS
            t.contains("bluetooth") -> Settings.ACTION_BLUETOOTH_SETTINGS
            t.contains("brightness") -> Settings.ACTION_DISPLAY_SETTINGS
            t.contains("airplane") -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return if (startIntent(Intent(action))) "Opening settings." else "I couldn't open settings."
    }

    // ---------- Web ----------

    private fun youtube(t: String): String {
        val q = t.removePrefix("play ").replace("on youtube", "").trim()
        val uri = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q))
        return if (startIntent(Intent(Intent.ACTION_VIEW, uri))) "Searching YouTube for $q." else "I couldn't open YouTube."
    }

    private fun webSearch(t: String): String {
        val q = t.removePrefix("search for ").removePrefix("search ").removePrefix("google ").trim()
        if (q.isEmpty()) return "What should I search for?"
        val uri = Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))
        return if (startIntent(Intent(Intent.ACTION_VIEW, uri))) "Searching for $q." else "I couldn't open the browser."
    }

    // ---------- Messages ----------

    private fun listenerEnabled(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    private fun readLatest(): String {
        val m = MessageStore.latest()
        if (m == null) {
            return if (listenerEnabled()) "No new messages." else "Please grant notification access first."
        }
        return "${m.app}, from ${m.sender}: ${m.text}"
    }

    private fun handleReply(t: String): String {
        val body = replyRegex.find(t)?.groupValues?.get(1)?.trim().orEmpty()
        if (body.isEmpty()) return "What should I say?"
        return replyToLatest(body.replaceFirstChar { it.uppercase() })
    }

    fun replyToLatest(text: String): String {
        val m = MessageStore.latest() ?: return "There's no message to reply to."
        if (m.replyAction == null) return "That ${m.app} message can't be answered from here."
        return if (MessageStore.sendReply(context, m, text)) {
            "Replied to ${m.sender}: $text"
        } else {
            "I couldn't send the reply. The notification may have expired."
        }
    }

    private fun suggestReply(reply: (String) -> Unit) {
        val m = MessageStore.latest()
        if (m == null) {
            reply("There's no recent message to reply to.")
            return
        }
        val key = Prefs.getGeminiKey(context)
        if (key.isBlank()) {
            reply("Try: " + MessageStore.CANNED.joinToString(". ") + ". Say reply, then your message.")
            return
        }
        val prompt = "Write one short, friendly reply (max 15 words) to this message from ${m.sender}: " +
            "\"${m.text}\". Output only the reply text."
        GeminiClient.ask(key, prompt) { result ->
            reply(
                result.fold(
                    { "Suggested reply: $it. Say reply, then the text, to send it." },
                    { "I couldn't reach the AI service." }
                )
            )
        }
    }

    // ---------- AI fallback ----------

    private fun askAi(question: String, reply: (String) -> Unit) {
        val key = Prefs.getGeminiKey(context)
        if (key.isBlank()) {
            reply(
                "I don't have a built-in answer for that. Add a free Gemini key with the AI KEY button " +
                    "for open conversation, or say search for, followed by your question."
            )
            return
        }
        GeminiClient.ask(key, question) { result ->
            reply(result.getOrElse { "I couldn't reach the AI service. Check your key and internet." })
        }
    }

    // ---------- Helpers ----------

    private fun startIntent(intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        private const val HELP =
            "Try: open WhatsApp. Call Mom. Set a timer for 5 minutes. Flashlight on. Battery. " +
                "Volume up. Search for weather. Play songs on YouTube. Read my last message. " +
                "Reply, I'll call you later."
    }
}
