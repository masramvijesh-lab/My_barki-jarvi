package com.jarvis.personalassistant

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Holds recently captured message notifications and can fire their built-in quick-reply action. */
object MessageStore {

    data class Incoming(
        val key: String,
        val app: String,
        val sender: String,
        val text: String,
        val time: Long,
        val replyAction: Notification.Action?
    )

    val CANNED = listOf(
        "Okay 👍",
        "Thanks!",
        "I'm busy right now, will call you back.",
        "On my way."
    )

    private val items = ArrayList<Incoming>()
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    var listener: (() -> Unit)? = null

    @Synchronized
    fun add(message: Incoming) {
        items.removeAll { it.key == message.key }
        items.add(0, message)
        while (items.size > 20) items.removeAt(items.size - 1)
        main.post { listener?.invoke() }
    }

    @Synchronized
    fun latest(): Incoming? = items.firstOrNull()

    fun sendReply(context: Context, message: Incoming, text: String): Boolean {
        val action = message.replyAction ?: return false
        val remoteInputs = action.remoteInputs ?: return false
        val fillIn = Intent()
        val results = Bundle()
        for (input in remoteInputs) {
            results.putCharSequence(input.resultKey, text)
        }
        RemoteInput.addResultsToIntent(remoteInputs, fillIn, results)
        return try {
            action.actionIntent.send(context, 0, fillIn)
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        }
    }
}
