package app.pua.feature.habits

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.pua.feature.reminders.Recurrence
import app.pua.feature.reminders.Reminder
import app.pua.feature.reminders.RemindersRepository
import app.pua.feature.reminders.Repeat
import kotlinx.coroutines.flow.Flow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

@Entity(tableName = "habits")
data class Habit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Days per week to count as on track (7 = daily). */
    val targetPerWeek: Int = 7,
    /** Optional daily reminder, as minutes after midnight. */
    val remindAtMinute: Int? = null,
    val reminderId: Long? = null,
    val archived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "habit_checks", primaryKeys = ["habitId", "date"])
data class HabitCheck(val habitId: Long, val date: LocalDate)

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY id") fun habits(): Flow<List<Habit>>
    @Query("SELECT * FROM habits WHERE id = :id") suspend fun habit(id: Long): Habit?
    @Upsert suspend fun upsert(h: Habit): Long
    @Delete suspend fun delete(h: Habit)
    @Query("SELECT * FROM habit_checks WHERE date >= :from") fun checksSince(from: LocalDate): Flow<List<HabitCheck>>
    @Query("SELECT * FROM habit_checks WHERE habitId = :id ORDER BY date DESC") suspend fun checks(id: Long): List<HabitCheck>
    @Upsert suspend fun check(c: HabitCheck)
    @Delete suspend fun uncheck(c: HabitCheck)
    @Query("DELETE FROM habit_checks WHERE habitId = :id") suspend fun deleteChecks(id: Long)
}

object Streaks {
    /**
     * Consecutive days done ending today — or yesterday, so an unchecked today doesn't
     * break the streak until the day is over.
     */
    fun current(dates: Set<LocalDate>, today: LocalDate): Int {
        var day = if (today in dates) today else today.minusDays(1)
        var n = 0
        while (day in dates) { n++; day = day.minusDays(1) }
        return n
    }

    /** Consecutive weeks (Mon–Sun) meeting [target], ending with the last complete week or this one if already met. */
    fun weeks(dates: Set<LocalDate>, target: Int, today: LocalDate): Int {
        fun countIn(monday: LocalDate) = (0L..6L).count { monday.plusDays(it) in dates }
        var monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        if (countIn(monday) < target) monday = monday.minusWeeks(1)
        var n = 0
        while (countIn(monday) >= target) { n++; monday = monday.minusWeeks(1) }
        return n
    }
}

class HabitsRepository(private val dao: HabitDao, private val reminders: RemindersRepository) {
    val habits = dao.habits()
    fun checksSince(from: LocalDate) = dao.checksSince(from)
    suspend fun checks(id: Long) = dao.checks(id).map { it.date }.toSet()
    suspend fun habit(id: Long) = dao.habit(id)

    suspend fun toggle(habitId: Long, date: LocalDate, done: Boolean) {
        if (done) dao.check(HabitCheck(habitId, date)) else dao.uncheck(HabitCheck(habitId, date))
    }

    /** Saves and keeps the habit's daily reminder in sync. */
    suspend fun save(h: Habit): Long {
        var habit = h
        val old = h.reminderId?.let { reminders.get(it) }
        if (habit.remindAtMinute == null) {
            old?.let { reminders.delete(it) }
            habit = habit.copy(reminderId = null)
        } else {
            val t = LocalTime.of(habit.remindAtMinute!! / 60, habit.remindAtMinute!! % 60)
            val r = (old ?: Reminder(title = "", dueAt = 0)).copy(
                title = "Habit: ${habit.name}",
                dueAt = Recurrence.toEpoch(LocalDate.now().atTime(t)),
                repeat = Repeat.DAILY,
                done = false,
            )
            habit = habit.copy(reminderId = reminders.save(r))
        }
        return if (habit.id == 0L) dao.upsert(habit) else habit.id.also { dao.upsert(habit) }
    }

    suspend fun delete(h: Habit) {
        h.reminderId?.let { reminders.get(it) }?.let { reminders.delete(it) }
        dao.deleteChecks(h.id)
        dao.delete(h)
    }
}
