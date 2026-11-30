package app.pua.feature.reminders

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** All reminder state changes go through here so the DB and the scheduled alarms never disagree. */
class RemindersRepository(
    private val dao: ReminderDao,
    private val alarms: ReminderEffects,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    val all: Flow<List<Reminder>> = dao.observeAll()

    suspend fun get(id: Long) = dao.get(id)

    /** Creates or edits a reminder. Editing resets firing state so the new time is armed. */
    suspend fun save(r: Reminder): Long = mutex.withLock {
        val now = clock()
        var toSave = r.copy(firedAt = null, snoozedUntil = null, updatedAt = now)
        // A repeating rule whose first occurrence is already past starts at its next occurrence.
        if (toSave.isRepeating && toSave.dueAt <= now) {
            Recurrence.nextEpoch(toSave, now)?.let { toSave = toSave.copy(dueAt = it) }
        }
        val id = if (toSave.id == 0L) dao.upsert(toSave) else toSave.id.also { dao.upsert(toSave) }
        alarms.schedule(toSave.copy(id = id))
        id
    }

    suspend fun delete(r: Reminder) = mutex.withLock {
        alarms.cancel(r.id)
        alarms.dismiss(r.id)
        dao.delete(r)
    }

    /** Checkbox in the list. Repeating reminders skip to the next occurrence instead of finishing. */
    suspend fun toggleDone(r: Reminder) = mutex.withLock {
        val now = clock()
        val next = when {
            r.done -> r.copy(done = false, completedAt = null, firedAt = null, updatedAt = now)
            r.isRepeating -> r.copy(
                dueAt = Recurrence.nextEpoch(r, maxOf(now, r.dueAt)) ?: r.dueAt,
                firedAt = null, snoozedUntil = null, updatedAt = now,
            )
            else -> r.copy(done = true, completedAt = now, snoozedUntil = null, updatedAt = now)
        }
        dao.upsert(next)
        alarms.dismiss(r.id)
        alarms.schedule(next)
    }

    suspend fun fire(id: Long) = mutex.withLock {
        val r = dao.get(id) ?: return@withLock
        if (r.done) return@withLock
        val now = clock()
        val snoozeFire = r.snoozedUntil != null && r.snoozedUntil <= now + EARLY_TOLERANCE_MS
        val occurrence = if (snoozeFire) r.snoozedUntil!! else r.dueAt
        alarms.notify(r, occurrence)
        val next = when {
            snoozeFire -> r.copy(snoozedUntil = null)
            r.isRepeating -> r.copy(dueAt = Recurrence.nextEpoch(r, now) ?: r.dueAt, firedAt = null)
            else -> r.copy(firedAt = now)
        }.copy(updatedAt = now)
        dao.upsert(next)
        alarms.schedule(next)
    }

    /** "Done" on a notification: finishes a one-off; a repeating one has already advanced. */
    suspend fun completeFromNotification(id: Long) = mutex.withLock {
        val r = dao.get(id) ?: return@withLock
        alarms.dismiss(id)
        if (!r.isRepeating) {
            val now = clock()
            val next = r.copy(done = true, completedAt = now, snoozedUntil = null, updatedAt = now)
            dao.upsert(next)
            alarms.schedule(next)
        }
    }

    suspend fun snooze(id: Long, minutes: Int) = mutex.withLock {
        val r = dao.get(id) ?: return@withLock
        alarms.dismiss(id)
        val now = clock()
        val next = r.copy(snoozedUntil = now + minutes * 60_000L, updatedAt = now)
        dao.upsert(next)
        alarms.schedule(next)
    }

    /** After boot / time change / update. Alarms already in the past fire immediately. */
    suspend fun rescheduleAll() = mutex.withLock {
        dao.active().forEach { alarms.schedule(it) }
    }

    companion object {
        /** Alarms can fire slightly early; treat a snooze due within this window as the one firing. */
        private const val EARLY_TOLERANCE_MS = 5_000L
    }
}
