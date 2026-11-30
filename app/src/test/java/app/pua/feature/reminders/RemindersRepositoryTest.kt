package app.pua.feature.reminders

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

private class FakeDao : ReminderDao {
    val rows = linkedMapOf<Long, Reminder>()
    private var nextId = 1L
    override fun observeAll(): Flow<List<Reminder>> = MutableStateFlow(rows.values.toList())
    override suspend fun active() = rows.values.filter { !it.done }
    override suspend fun get(id: Long) = rows[id]
    override suspend fun upsert(reminder: Reminder): Long =
        if (reminder.id == 0L) nextId++.also { rows[it] = reminder.copy(id = it) } else { rows[reminder.id] = reminder; -1 }
    override suspend fun delete(reminder: Reminder) { rows.remove(reminder.id) }
}

private class FakeEffects : ReminderEffects {
    val scheduled = mutableMapOf<Long, Long>()
    val notified = mutableListOf<Pair<Long, Long>>()
    override fun schedule(r: Reminder) { r.nextAlarmAt()?.let { scheduled[r.id] = it } ?: scheduled.remove(r.id) }
    override fun cancel(id: Long) { scheduled.remove(id) }
    override fun notify(r: Reminder, occurrenceAt: Long) { notified += r.id to occurrenceAt }
    override fun dismiss(id: Long) {}
}

class RemindersRepositoryTest {
    private val zone = ZoneId.systemDefault()
    private fun ms(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    private var now = ms("2026-12-01T08:00")
    private val dao = FakeDao()
    private val fx = FakeEffects()
    private val repo = RemindersRepository(dao, fx) { now }

    @Test fun oneOffFiresOnceAndStaysOpenUntilDone() = runBlocking {
        val id = repo.save(Reminder(title = "Call", dueAt = ms("2026-12-01T09:00")))
        assertEquals(ms("2026-12-01T09:00"), fx.scheduled[id])

        now = ms("2026-12-01T09:00"); repo.fire(id)
        assertEquals(1, fx.notified.size)
        assertNull("no further alarm after firing", fx.scheduled[id])
        assertTrue(!dao.rows[id]!!.done)

        repo.completeFromNotification(id)
        assertTrue(dao.rows[id]!!.done)
    }

    @Test fun repeatingAdvancesOnFire() = runBlocking {
        val id = repo.save(Reminder(title = "Pills", dueAt = ms("2026-12-01T09:00"), repeat = Repeat.DAILY))
        now = ms("2026-12-01T09:00"); repo.fire(id)
        assertEquals(ms("2026-12-02T09:00"), dao.rows[id]!!.dueAt)
        assertEquals(ms("2026-12-02T09:00"), fx.scheduled[id])
    }

    @Test fun snoozeFiresThenResumesSchedule() = runBlocking {
        val id = repo.save(Reminder(title = "Pills", dueAt = ms("2026-12-01T09:00"), repeat = Repeat.DAILY))
        now = ms("2026-12-01T09:00"); repo.fire(id)
        now = ms("2026-12-01T09:01"); repo.snooze(id, 10)
        assertEquals(ms("2026-12-01T09:11"), fx.scheduled[id])

        now = ms("2026-12-01T09:11"); repo.fire(id)
        assertEquals(ms("2026-12-01T09:11"), fx.notified.last().second)
        assertEquals("daily occurrence untouched by snooze", ms("2026-12-02T09:00"), fx.scheduled[id])
    }

    @Test fun savingPastRepeatingStartsAtNextOccurrence() = runBlocking {
        val id = repo.save(Reminder(title = "Gym", dueAt = ms("2026-11-20T07:00"), repeat = Repeat.DAILY))
        assertEquals(ms("2026-12-02T07:00"), dao.rows[id]!!.dueAt)
    }

    @Test fun checkingRepeatingSkipsToNext() = runBlocking {
        val id = repo.save(Reminder(title = "Water plants", dueAt = ms("2026-12-01T10:00"), repeat = Repeat.WEEKLY))
        repo.toggleDone(dao.rows[id]!!)
        assertEquals(ms("2026-12-08T10:00"), dao.rows[id]!!.dueAt)
        assertTrue(!dao.rows[id]!!.done)
    }

    @Test fun rescheduleAllRearmsMissedOneOff() = runBlocking {
        val id = repo.save(Reminder(title = "Missed", dueAt = ms("2026-12-01T09:00")))
        fx.scheduled.clear() // simulate reboot
        now = ms("2026-12-01T12:00"); repo.rescheduleAll()
        assertEquals("past alarm is set so it fires immediately", ms("2026-12-01T09:00"), fx.scheduled[id])
    }
}
