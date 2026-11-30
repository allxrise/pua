package app.pua.feature.reminders

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

enum class Repeat { NONE, DAILY, WEEKLY, MONTHLY, YEARLY }

/**
 * A reminder. Time-based for now; location triggers get their own columns in phase 4.
 *
 * Firing model: [dueAt] is the current occurrence. When it fires, a repeating reminder advances
 * [dueAt] to the next occurrence right away; a one-off records [firedAt] and stays open until
 * marked done. [snoozedUntil] is an extra one-shot alarm on top of that.
 */
@Entity(tableName = "reminders")
data class Reminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val details: String = "",
    /** Epoch millis of the current occurrence. */
    val dueAt: Long,
    val repeat: Repeat = Repeat.NONE,
    /** Every N days/weeks/months/years. */
    val repeatInterval: Int = 1,
    /** WEEKLY only: bitmask, Monday = bit 0 … Sunday = bit 6. 0 = the weekday of [dueAt]. */
    val weekdays: Int = 0,
    val done: Boolean = false,
    val completedAt: Long? = null,
    val firedAt: Long? = null,
    val snoozedUntil: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    /** When the next alarm for this reminder should go off, or null if none is pending. */
    fun nextAlarmAt(): Long? = when {
        done -> null
        snoozedUntil != null -> snoozedUntil
        firedAt == null || firedAt < dueAt -> dueAt
        else -> null
    }

    val isRepeating get() = repeat != Repeat.NONE
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY done ASC, dueAt ASC")
    fun observeAll(): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders WHERE done = 0")
    suspend fun active(): List<Reminder>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: Long): Reminder?

    @Upsert
    suspend fun upsert(reminder: Reminder): Long

    @Delete
    suspend fun delete(reminder: Reminder)
}
