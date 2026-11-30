package app.pua.feature.reminders

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

enum class Repeat { NONE, DAILY, WEEKLY, MONTHLY, YEARLY }

enum class PlaceEvent { ENTER, EXIT }

/** A saved place for location reminders. */
@Entity(tableName = "places")
data class Place(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val lat: Double,
    val lng: Double,
    /** Geofences under ~100 m are unreliable. */
    val radiusM: Float = 150f,
)

/**
 * A reminder, triggered either by time ([dueAt]) or by a place ([placeId] + [placeEvent]).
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
    /** Set for place reminders; [dueAt] is then just the creation time and never alarms. */
    val placeId: Long? = null,
    val placeEvent: PlaceEvent? = null,
    /** Place reminders: fire every arrival/departure instead of once. */
    @ColumnInfo(defaultValue = "0") val placeRepeat: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    /** When the next alarm for this reminder should go off, or null if none is pending. */
    fun nextAlarmAt(): Long? = when {
        done -> null
        snoozedUntil != null -> snoozedUntil
        isPlace -> null
        firedAt == null || firedAt < dueAt -> dueAt
        else -> null
    }

    /** Whether this reminder's geofence should currently be registered. */
    fun wantsGeofence(): Boolean = isPlace && !done && (placeRepeat || firedAt == null)

    val isPlace get() = placeId != null
    val isRepeating get() = !isPlace && repeat != Repeat.NONE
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

@Dao
interface PlaceDao {
    @Query("SELECT * FROM places ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Place>>

    @Query("SELECT * FROM places")
    suspend fun all(): List<Place>

    @Query("SELECT * FROM places WHERE id = :id")
    suspend fun get(id: Long): Place?

    @Upsert
    suspend fun upsert(place: Place): Long

    @Delete
    suspend fun delete(place: Place)

    @Query("SELECT COUNT(*) FROM reminders WHERE placeId = :id AND done = 0")
    suspend fun activeReminderCount(id: Long): Int
}
