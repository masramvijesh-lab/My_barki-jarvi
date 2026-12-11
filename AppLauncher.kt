package com.jarvis.personalassistant

import android.content.Context
import android.content.Intent

object AppLauncher {

    data class AppInfo(val label: String, val packageName: String)

    private val aliases = mapOf(
        "insta" to listOf("instagram"),
        "yt" to listOf("youtube"),
        "gallery" to listOf("gallery", "photos"),
        "photos" to listOf("photos", "gallery"),
        "messages" to listOf("messages", "messaging"),
        "sms" to listOf("messages", "messaging"),
        "browser" to listOf("chrome", "browser"),
        "mail" to listOf("gmail", "email"),
        "map" to listOf("maps"),
        "playstore" to listOf("playstore")
    )

    private fun norm(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

    @Suppress("DEPRECATION")
    fun listApps(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { AppInfo(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
    }

    fun find(context: Context, query: String): AppInfo? {
        val q = norm(query)
        if (q.isEmpty()) return null
        val candidates = aliases[q] ?: listOf(q)
        val apps = listApps(context)
        for (c in candidates) {
            apps.firstOrNull { norm(it.label) == c }?.let { return it }
            apps.firstOrNull { norm(it.label).startsWith(c) }?.let { return it }
            apps.firstOrNull { norm(it.label).contains(c) }?.let { return it }
        }
        return null
    }

    fun launch(context: Context, app: AppInfo): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
}
