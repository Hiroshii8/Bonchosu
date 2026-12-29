package com.hiroshi.bonchosu.capture

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What happened to one notification from an app you picked. */
enum class CaptureOutcome {
    /** Saved, waiting in the review inbox. */
    REVIEW,
    /** Saved and confirmed straight away (auto-save on, category sure). */
    SAVED,
    /** Same wallet, type and amount a moment ago: treated as a repeat. */
    DUPLICATE,
    /** Read, but no payment found in the wording (or no amount). */
    NOT_A_PAYMENT,
    /** Auto-capture is switched off. */
    OFF,
}

data class CaptureEntry(
    val at: Long,
    val packageName: String,
    val title: String,
    val text: String,
    val outcome: CaptureOutcome,
)

data class CaptureLogState(
    /** When Android last connected the listener; null = not since the app started. */
    val connectedAt: Long? = null,
    /** Recent notifications from picked apps, newest first. Kept on this phone only, never backed up. */
    val entries: List<CaptureEntry> = emptyList(),
    /** Package names of other apps that posted notifications lately (no content), newest first. */
    val otherApps: List<String> = emptyList(),
)

/**
 * A small diagnostic log for the auto-capture check screen, so you can see why something was or wasn't recorded.
 * Stored in the app's private files (not in backups). Notification text is kept only for apps you picked.
 */
class CaptureLog(context: Context) {
    private val file = File(context.filesDir, "capture-log.json")
    private val state = MutableStateFlow(load())
    val flow: StateFlow<CaptureLogState> = state.asStateFlow()

    @Synchronized
    fun connected(at: Long = System.currentTimeMillis()) = update { it.copy(connectedAt = at) }

    @Synchronized
    fun record(entry: CaptureEntry) = update { s -> s.copy(entries = (listOf(entry) + s.entries).take(MAX_ENTRIES)) }

    /** An app that isn't picked posted something: remember only its package name. */
    @Synchronized
    fun sawOtherApp(packageName: String) = update { s ->
        if (s.otherApps.firstOrNull() == packageName) s
        else s.copy(otherApps = (listOf(packageName) + s.otherApps.filter { it != packageName }).take(MAX_OTHER_APPS))
    }

    @Synchronized
    fun clear() = update { CaptureLogState(connectedAt = it.connectedAt) }

    private fun update(change: (CaptureLogState) -> CaptureLogState) {
        val next = change(state.value)
        if (next == state.value) return
        state.value = next
        runCatching { file.writeText(encode(next)) }
    }

    private fun load(): CaptureLogState = runCatching { decode(file.readText()) }.getOrDefault(CaptureLogState())

    companion object {
        private const val MAX_ENTRIES = 20
        private const val MAX_OTHER_APPS = 12

        fun encode(s: CaptureLogState): String = JSONObject().apply {
            s.connectedAt?.let { put("connectedAt", it) }
            put("entries", JSONArray(s.entries.map { e ->
                JSONObject().put("at", e.at).put("pkg", e.packageName).put("title", e.title).put("text", e.text).put("outcome", e.outcome.name)
            }))
            put("otherApps", JSONArray(s.otherApps))
        }.toString()

        fun decode(raw: String): CaptureLogState {
            val o = JSONObject(raw)
            val entries = o.optJSONArray("entries") ?: JSONArray()
            val others = o.optJSONArray("otherApps") ?: JSONArray()
            return CaptureLogState(
                connectedAt = if (o.has("connectedAt")) o.getLong("connectedAt") else null,
                entries = (0 until entries.length()).mapNotNull { i ->
                    val e = entries.getJSONObject(i)
                    val outcome = CaptureOutcome.entries.firstOrNull { it.name == e.optString("outcome") } ?: return@mapNotNull null
                    CaptureEntry(e.getLong("at"), e.getString("pkg"), e.optString("title"), e.optString("text"), outcome)
                },
                otherApps = (0 until others.length()).map { others.getString(it) },
            )
        }
    }
}
