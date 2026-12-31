package com.hiroshi.bonchosu.capture

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.hiroshi.bonchosu.BonchosuApplication
import com.hiroshi.bonchosu.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Receives every notification posted on the phone (think: message consumer).
 * Only runs when the auto-capture flag is on: CaptureController enables/disables this component.
 */
class TransactionListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val container get() = (application as BonchosuApplication).container

    /** Android has bound the listener: notifications will now arrive. Shown on the check screen. */
    override fun onListenerConnected() {
        container.captureLog.connected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return // summaries repeat the children

        val (title, text) = NotificationText.of(n)
        if (title.isBlank() && text.isBlank()) return

        if (BuildConfig.DEBUG && DEBUG_CAPTURE) {
            Log.d(TAG, "pkg=${sbn.packageName} | title=$title | text=$text")
        }
        val pkg = sbn.packageName
        scope.launch {
            // Which apps count (only the ones you picked) is decided in the processor.
            val outcome = runCatching { container.captureProcessor.handle(pkg, title, text, sbn.postTime) }
                .onFailure { Log.w(TAG, "capture failed", it) }
                .getOrNull()
            val log = container.captureLog
            if (outcome == null) log.sawOtherApp(pkg) else log.record(CaptureEntry(sbn.postTime, pkg, title, text, outcome))
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "NotifCapture"

        /**
         * Set to true while collecting real samples from your banks (debug builds only).
         * It logs EVERY app's notifications, so never leave it on day to day.
         */
        const val DEBUG_CAPTURE = false
    }
}

/**
 * Pulls the readable text out of a notification. Banks use different styles: plain text, expanded "big text",
 * a list of lines (inbox style), chat style (messages), or only a ticker line, so all of them are tried.
 */
object NotificationText {
    fun of(n: Notification): Pair<String, String> {
        val e = n.extras ?: Bundle.EMPTY
        val title = (e.getCharSequence(Notification.EXTRA_TITLE_BIG) ?: e.getCharSequence(Notification.EXTRA_TITLE))
            ?.toString().orEmpty().trim()

        val parts = buildList {
            add(e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))
            e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.let { addAll(it) }
            @Suppress("DEPRECATION")
            e.getParcelableArray(Notification.EXTRA_MESSAGES)?.forEach { m -> add((m as? Bundle)?.getCharSequence("text")) }
            add(e.getCharSequence(Notification.EXTRA_SUB_TEXT))
            add(e.getCharSequence(Notification.EXTRA_SUMMARY_TEXT))
        }
        var text = combine(parts.map { it?.toString() }, title)
        if (text.isBlank()) text = n.tickerText?.toString()?.trim().orEmpty()
        return title to text
    }

    /**
     * Distinct, non-blank pieces joined with ". ", dropping a piece that only repeats the title or is already part of
     * a longer piece (the short text is usually the start of the big text).
     */
    fun combine(parts: List<String?>, title: String): String {
        val pieces = parts.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.filter { it != title }.distinct()
        return pieces.filterNot { piece -> pieces.any { other -> other != piece && other.contains(piece) } }.joinToString(". ")
    }
}
