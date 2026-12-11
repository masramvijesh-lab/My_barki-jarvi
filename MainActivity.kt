package com.jarvis.personalassistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), VoiceEngine.Listener {

    private lateinit var voice: VoiceEngine
    private lateinit var processor: CommandProcessor
    private lateinit var reactor: ReactorView
    private lateinit var tvStatus: TextView
    private lateinit var tvHeard: TextView
    private lateinit var tvReply: TextView
    private lateinit var tvClock: TextView
    private lateinit var tvBattery: TextView
    private lateinit var tvRam: TextView
    private lateinit var tvMessage: TextView
    private lateinit var tvNotifBanner: TextView
    private lateinit var quickReplies: LinearLayout
    private lateinit var etCommand: EditText

    private val handler = Handler(Looper.getMainLooper())
    private val clockFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private var listenAfterPermission = false

    private val ticker = object : Runnable {
        override fun run() {
            updateStats()
            handler.postDelayed(this, 1000L)
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            if (grants[Manifest.permission.RECORD_AUDIO] == true) {
                if (listenAfterPermission) {
                    listenAfterPermission = false
                    voice.listen()
                }
            } else {
                listenAfterPermission = false
                showReply("I need microphone permission to hear you. You can still type commands.")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        reactor = findViewById(R.id.reactor)
        tvStatus = findViewById(R.id.tvStatus)
        tvHeard = findViewById(R.id.tvHeard)
        tvReply = findViewById(R.id.tvReply)
        tvClock = findViewById(R.id.tvClock)
        tvBattery = findViewById(R.id.tvBattery)
        tvRam = findViewById(R.id.tvRam)
        tvMessage = findViewById(R.id.tvMessage)
        tvNotifBanner = findViewById(R.id.tvNotifBanner)
        quickReplies = findViewById(R.id.quickReplies)
        etCommand = findViewById(R.id.etCommand)

        voice = VoiceEngine(this, this)
        processor = CommandProcessor(this)

        reactor.setOnClickListener { startListening() }
        findViewById<Button>(R.id.btnMic).setOnClickListener { startListening() }
        findViewById<Button>(R.id.btnSend).setOnClickListener { submitTyped() }
        findViewById<TextView>(R.id.btnKey).setOnClickListener { showKeyDialog() }
        tvNotifBanner.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        etCommand.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitTyped()
                true
            } else {
                false
            }
        }
    }

    override fun onStart() {
        super.onStart()
        handler.post(ticker)
        MessageStore.listener = { refreshMessagePanel() }
        refreshMessagePanel()
    }

    override fun onStop() {
        handler.removeCallbacks(ticker)
        MessageStore.listener = null
        super.onStop()
    }

    override fun onDestroy() {
        voice.shutdown()
        super.onDestroy()
    }

    // ---------- Voice callbacks ----------

    override fun onListening() {
        reactor.mode = ReactorView.Mode.LISTENING
        setStatus("LISTENING")
    }

    override fun onPartial(text: String) {
        tvHeard.text = "> $text"
    }

    override fun onResult(text: String) {
        handleCommand(text)
    }

    override fun onError(message: String) {
        reactor.mode = ReactorView.Mode.IDLE
        setStatus("STANDBY")
        tvHeard.text = message
    }

    override fun onSpeakingDone() {
        reactor.mode = ReactorView.Mode.IDLE
        setStatus("SYSTEMS ONLINE")
    }

    // ---------- Actions ----------

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun startListening() {
        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
            listenAfterPermission = true
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.READ_CONTACTS,
                    Manifest.permission.CALL_PHONE
                )
            )
            return
        }
        voice.listen()
    }

    private fun submitTyped() {
        val text = etCommand.text.toString().trim()
        if (text.isEmpty()) return
        etCommand.setText("")
        handleCommand(text)
    }

    private fun handleCommand(text: String) {
        tvHeard.text = "> $text"
        setStatus("PROCESSING")
        processor.process(text) { answer ->
            if (!isFinishing && !isDestroyed) showReply(answer)
        }
    }

    private fun showReply(text: String) {
        tvReply.text = text
        reactor.mode = ReactorView.Mode.SPEAKING
        setStatus("RESPONDING")
        voice.speak(text)
    }

    private fun setStatus(text: String) {
        tvStatus.text = text
    }

    private fun sendQuickReply(text: String) {
        showReply(processor.replyToLatest(text))
    }

    // ---------- Dashboard ----------

    private fun updateStats() {
        tvClock.text = "TIME\n" + clockFormat.format(Date())
        val pct = SystemInfo.batteryPercent(this)
        val charging = if (SystemInfo.isCharging(this)) " +" else ""
        tvBattery.text = "BATTERY\n$pct%$charging"
        tvRam.text = "MEMORY\n" + SystemInfo.ramUsedPercent(this) + "%"
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        tvNotifBanner.visibility = if (enabled) View.GONE else View.VISIBLE
    }

    private fun refreshMessagePanel() {
        val msg = MessageStore.latest()
        quickReplies.removeAllViews()
        if (msg == null) {
            tvMessage.text = "No messages captured yet."
            return
        }
        val canReply = msg.replyAction != null
        tvMessage.text = "${msg.app} - ${msg.sender}\n${msg.text}" +
            if (canReply) "" else "\n(quick reply not available for this app)"
        if (canReply) {
            for (suggestion in MessageStore.CANNED) {
                quickReplies.addView(makeChip(suggestion) { sendQuickReply(suggestion) })
            }
        }
    }

    private fun makeChip(label: String, onClick: () -> Unit): TextView {
        val chip = TextView(this)
        chip.text = label
        chip.setTextColor(ContextCompat.getColor(this, R.color.cyan))
        chip.textSize = 13f
        chip.setPadding(dp(14), dp(8), dp(14), dp(8))
        chip.setBackgroundResource(R.drawable.bg_chip)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.marginEnd = dp(8)
        chip.layoutParams = lp
        chip.setOnClickListener { onClick() }
        return chip
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun showKeyDialog() {
        val input = EditText(this)
        input.hint = "Gemini API key"
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        input.setText(Prefs.getGeminiKey(this))
        AlertDialog.Builder(this)
            .setTitle("Free Gemini API key")
            .setMessage(
                "Optional. Create a free key at aistudio.google.com/apikey to let JARVIS answer " +
                    "open questions. Leave empty to use offline commands only."
            )
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                Prefs.setGeminiKey(this, input.text.toString().trim())
                showReply("AI key saved.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
