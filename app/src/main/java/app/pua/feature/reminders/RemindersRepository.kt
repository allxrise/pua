package app.pua.feature.reminders

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** All reminder state changes go through here so the DB and the scheduled alarms never disagree. */
class RemindersRepository(
    private val dao: ReminderDao,
    private val placeDao: PlaceDao,
    private val alarms: ReminderEffects,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    val all: Flow<List<Reminder>> = dao.observeAll()
    val places: Flow<List<Place>> = placeDao.observeAll()

    suspend fun place(id: Long) = placeDao.get(id)

    private suspend fun arm(r: Reminder) = alarms.schedule(r, r.placeId?.let { placeDao.get(it) })

    suspend fun savePlace(p: Place): Long = mutex.withLock {
        val id = if (p.id == 0L) placeDao.upsert(p) else p.id.also { placeDao.upsert(p) }
        // Moving a place must move every geofence that uses it.
        dao.active().filter { it.placeId == id }.forEach { alarms.schedule(it, p.copy(id = id)) }
        id
    }

    /** Deleting a place also deletes its open reminders (they could never fire). */
    suspend fun deletePlace(p: Place) = mutex.withLock {
        dao.active().filter { it.placeId == p.id }.forEach { alarms.cancel(it.id); dao.delete(it) }
        placeDao.delete(p)
    }

    /** Geofence transition for reminder [id]. */
    suspend fun fireAtPlace(id: Long) = mutex.withLock {
        val r = dao.get(id) ?: return@withLock
        if (!r.wantsGeofence()) return@withLock
        val now = clock()
        // GPS jitter at the fence edge can re-trigger; ignore repeats within a few minutes.
        if (r.firedAt != null && now - r.firedAt < PLACE_DEBOUNCE_MS) return@withLock
        val place = r.placeId?.let { placeDao.get(it) }
        alarms.notify(r, now, place)
        val next = r.copy(firedAt = now, updatedAt = now)
        dao.upsert(next)
        arm(next)
    }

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
        arm(toSave.copy(id = id))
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
            r.isPlace && r.placeRepeat -> r.copy(firedAt = null, snoozedUntil = null, updatedAt = now)
            r.isRepeating -> r.copy(
                dueAt = Recurrence.nextEpoch(r, maxOf(now, r.dueAt)) ?: r.dueAt,
                firedAt = null, snoozedUntil = null, updatedAt = now,
            )
            else -> r.copy(done = true, completedAt = now, snoozedUntil = null, updatedAt = now)
        }
        dao.upsert(next)
        alarms.dismiss(r.id)
        arm(next)
    }

    suspend fun fire(id: Long) = mutex.withLock {
        val r = dao.get(id) ?: return@withLock
        if (r.done) return@withLock
        val now = clock()
        val snoozeFire = r.snoozedUntil != null && r.snoozedUntil <= now + EARLY_TOLERANCE_MS
        val occurrence = if (snoozeFire) r.snoozedUntil!! else r.dueAt
        alarms.notify(r, occurrence, r.placeId?.let { placeDao.get(it) })
        val next = when {
            snoozeFire -> r.copy(snoozedUntil = null)
            r.isRepeating -> r.copy(dueAt = Recurrence.nextEpoch(r, now) ?: r.dueAt, firedAt = null)
            else -> r.copy(firedAt = now)
        }.copy(updatedAt = now)
        dao.upsert(next)
        arm(next)
    }

    /** "Done" on a notification: finishes a one-off; a repeating one has already advanced. */
    suspend fun completeFromNotification(id: Long) = mutex.withLock {
        val r = dao.get(id) ?: return@withLock
        alarms.dismiss(id)
        if (!r.isRepeating && !(r.isPlace && r.placeRepeat)) {
            val now = clock()
            val next = r.copy(done = true, completedAt = now, snoozedUntil = null, updatedAt = now)
            dao.upsert(next)
            arm(next)
        }
    }

    suspend fun snooze(id: Long, minutes: Int) = mutex.withLock {
        val r = dao.get(id) ?: return@withLock
        alarms.dismiss(id)
        val now = clock()
        val next = r.copy(snoozedUntil = now + minutes * 60_000L, updatedAt = now)
        dao.upsert(next)
        arm(next)
    }

    /** After boot / time change / update. Alarms already in the past fire immediately. */
    suspend fun rescheduleAll() = mutex.withLock {
        dao.active().forEach { arm(it) }
    }

    companion object {
        private const val PLACE_DEBOUNCE_MS = 5 * 60_000L
        /** Alarms can fire slightly early; treat a snooze due within this window as the one firing. */
        private const val EARLY_TOLERANCE_MS = 5_000L
    }
}
