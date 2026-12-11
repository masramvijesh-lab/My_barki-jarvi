package com.jarvis.personalassistant

import android.content.Context

object Prefs {
    private const val FILE = "jarvis_prefs"
    private const val KEY_GEMINI = "gemini_key"

    fun getGeminiKey(context: Context): String =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_GEMINI, "") ?: ""

    fun setGeminiKey(context: Context, key: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GEMINI, key)
            .apply()
    }
}
