package com.jarvis.personalassistant

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Optional free-tier Gemini client. Uses the user's own free API key from Google AI Studio.
 * If the model name is ever retired, change MODEL below.
 */
object GeminiClient {

    private const val MODEL = "gemini-2.5-flash"

    private const val SYSTEM_PROMPT =
        "You are JARVIS, a concise, witty voice assistant on an Android phone. " +
            "Answer in at most three short sentences, in plain text with no markdown."

    fun ask(apiKey: String, prompt: String, onDone: (Result<String>) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            val result = runCatching {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent")
                val conn = url.openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 15000
                    conn.readTimeout = 30000
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setRequestProperty("x-goog-api-key", apiKey)

                    val body = JSONObject()
                        .put(
                            "systemInstruction",
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT))
                            )
                        )
                        .put(
                            "contents",
                            JSONArray().put(
                                JSONObject()
                                    .put("role", "user")
                                    .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                            )
                        )

                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

                    val code = conn.responseCode
                    if (code !in 200..299) throw IOException("Gemini error $code")
                    val text = conn.inputStream.bufferedReader().use { it.readText() }

                    JSONObject(text)
                        .getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")
                        .replace("*", "")
                        .replace("#", "")
                        .trim()
                } finally {
                    conn.disconnect()
                }
            }
            main.post { onDone(result) }
        }.start()
    }
}
