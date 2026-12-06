package com.pixel.powerguard.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory ring buffer of the most recent events, exposed as a StateFlow for
 * Compose, and mirrored into a small append-only file so the last 20 events
 * survive a service restart (an accessibility service is killed and recreated
 * whenever the user toggles it or the system recycles it).
 *
 * The PIN is never part of any event detail string.
 */
@Singleton
class EventRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        const val CAPACITY = 20
        private const val FILE = "events.log"
    }

    private val _events = MutableStateFlow<List<GuardEvent>>(emptyList())
    val events: StateFlow<List<GuardEvent>> = _events.asStateFlow()

    private val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    init {
        // Reload the persisted tail at construction.
        val file = context.getFileStreamPath(FILE)
        if (file.exists()) {
            val parsed = file.readLines().mapNotNull { line -> parse(line) }
            _events.value = parsed.takeLast(CAPACITY)
        }
    }

    /** Records an event; keeps only the newest [CAPACITY] entries. */
    @Synchronized
    fun record(event: GuardEvent) {
        val next = (_events.value + event).takeLast(CAPACITY)
        _events.value = next
        context.openFileOutput(FILE, Context.MODE_PRIVATE).use { out ->
            out.write(next.joinToString("\n") { serialize(it) }.toByteArray())
        }
    }

    fun recordDetected(detail: String = "") = record(GuardEvent(System.currentTimeMillis(), GuardEvent.Kind.DETECTED, detail))
    fun recordBlocked(detail: String = "") = record(GuardEvent(System.currentTimeMillis(), GuardEvent.Kind.BLOCKED, detail))
    fun recordAllowed(detail: String = "") = record(GuardEvent(System.currentTimeMillis(), GuardEvent.Kind.ALLOWED, detail))
    fun recordLockout(detail: String = "") = record(GuardEvent(System.currentTimeMillis(), GuardEvent.Kind.LOCKOUT, detail))
    fun recordInfo(detail: String = "") = record(GuardEvent(System.currentTimeMillis(), GuardEvent.Kind.INFO, detail))

    /** Clears history (offered in Settings; requires PIN in UI flow). */
    @Synchronized
    fun clear() {
        _events.value = emptyList()
        context.deleteFile(FILE)
    }

    private fun parse(line: String): GuardEvent? {
        val parts = line.split("§")
        if (parts.size != 3) return null
        val ts = parts[0].toLongOrNull() ?: return null
        val kind = try { GuardEvent.Kind.valueOf(parts[1]) } catch (_: Exception) { return null }
        return GuardEvent(ts, kind, parts[2])
    }

    /** "1700000000000§DETECTED§score=4" style serialization for the file. */
    private fun serialize(event: GuardEvent): String = "${event.timestampMillis}§${event.kind.name}§${event.detail}"

    /** Formats a timestamp for the dashboard list. */
    fun formatTime(millis: Long): String = format.format(Date(millis))

    // expose serializer for record()
    internal fun toLine(event: GuardEvent): String = serialize(event)
}
