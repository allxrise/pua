package app.pua.feature.gym

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "exercises", indices = [Index("name", unique = true)])
data class Exercise(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val muscle: String = "",
    val equipment: String = "",
    val custom: Boolean = false,
)

@Entity(tableName = "routines")
data class Routine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int = 0,
)

/** One planned exercise inside a routine. */
@Entity(tableName = "routine_items", indices = [Index("routineId")])
data class RoutineItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routineId: Long,
    val exerciseId: Long,
    val position: Int,
    val sets: Int = 3,
    val reps: Int = 8,
)

@Entity(tableName = "workout_sessions")
data class WorkoutSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routineId: Long? = null,
    val name: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val note: String = "",
)

/** A performed (or planned, until [done]) set. Weight in kg. */
@Entity(tableName = "set_entries", indices = [Index("sessionId"), Index("exerciseId")])
data class SetEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: Long,
    /** Order of the exercise within the session. */
    val exerciseOrder: Int,
    val setIndex: Int,
    val weight: Double,
    val reps: Int,
    val done: Boolean = false,
    val completedAt: Long? = null,
)

/** Row for history/stat queries. */
data class SessionSummary(
    val id: Long,
    val name: String,
    val startedAt: Long,
    val endedAt: Long?,
    val sets: Int,
    val volume: Double,
)

data class SetWithTime(
    val sessionId: Long,
    val startedAt: Long,
    val weight: Double,
    val reps: Int,
)

@Dao
interface GymDao {
    // Exercises
    @Query("SELECT * FROM exercises ORDER BY name COLLATE NOCASE")
    fun exercises(): Flow<List<Exercise>>

    @Query("SELECT COUNT(*) FROM exercises")
    suspend fun exerciseCount(): Int

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertExercises(list: List<Exercise>)

    @Upsert suspend fun upsertExercise(e: Exercise): Long

    @Query("SELECT * FROM exercises WHERE id = :id") suspend fun exercise(id: Long): Exercise?

    @Query("SELECT * FROM exercises WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun exerciseByName(name: String): Exercise?

    // Routines
    @Query("SELECT * FROM routines ORDER BY position, id") fun routines(): Flow<List<Routine>>
    @Query("SELECT * FROM routines WHERE id = :id") suspend fun routine(id: Long): Routine?
    @Upsert suspend fun upsertRoutine(r: Routine): Long
    @Delete suspend fun deleteRoutine(r: Routine)
    @Query("SELECT * FROM routine_items WHERE routineId = :id ORDER BY position") fun routineItems(id: Long): Flow<List<RoutineItem>>
    @Query("SELECT * FROM routine_items WHERE routineId = :id ORDER BY position") suspend fun routineItemsNow(id: Long): List<RoutineItem>
    @Query("SELECT * FROM routine_items ORDER BY routineId, position") fun allRoutineItems(): Flow<List<RoutineItem>>
    @Upsert suspend fun upsertRoutineItem(i: RoutineItem): Long
    @Delete suspend fun deleteRoutineItem(i: RoutineItem)
    @Query("DELETE FROM routine_items WHERE routineId = :id") suspend fun deleteRoutineItems(id: Long)

    // Sessions
    @Query("SELECT * FROM workout_sessions WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    fun activeSession(): Flow<WorkoutSession?>

    @Query("SELECT * FROM workout_sessions WHERE id = :id") suspend fun session(id: Long): WorkoutSession?
    @Query("SELECT * FROM workout_sessions WHERE id = :id") fun observeSession(id: Long): Flow<WorkoutSession?>
    @Upsert suspend fun upsertSession(s: WorkoutSession): Long
    @Delete suspend fun deleteSession(s: WorkoutSession)

    @Query(
        """SELECT s.id, s.name, s.startedAt, s.endedAt,
           COUNT(e.id) AS sets, COALESCE(SUM(e.weight * e.reps), 0) AS volume
           FROM workout_sessions s LEFT JOIN set_entries e ON e.sessionId = s.id AND e.done = 1
           WHERE s.endedAt IS NOT NULL GROUP BY s.id ORDER BY s.startedAt DESC LIMIT :limit""",
    )
    fun history(limit: Int = 50): Flow<List<SessionSummary>>

    // Sets
    @Query("SELECT * FROM set_entries WHERE sessionId = :id ORDER BY exerciseOrder, setIndex")
    fun sets(id: Long): Flow<List<SetEntry>>

    @Query("SELECT * FROM set_entries WHERE sessionId = :id ORDER BY exerciseOrder, setIndex")
    suspend fun setsNow(id: Long): List<SetEntry>

    @Upsert suspend fun upsertSet(s: SetEntry): Long
    @Delete suspend fun deleteSet(s: SetEntry)
    @Query("DELETE FROM set_entries WHERE sessionId = :id AND done = 0") suspend fun deleteUndoneSets(id: Long)

    /** Sets from the most recent finished session that included this exercise ("last time"). */
    @Query(
        """SELECT e.* FROM set_entries e WHERE e.exerciseId = :exerciseId AND e.done = 1 AND e.sessionId = (
             SELECT s.id FROM workout_sessions s JOIN set_entries x ON x.sessionId = s.id
             WHERE x.exerciseId = :exerciseId AND x.done = 1 AND s.endedAt IS NOT NULL AND s.id != :excludeSession
             ORDER BY s.startedAt DESC LIMIT 1)
           ORDER BY e.setIndex""",
    )
    suspend fun lastSets(exerciseId: Long, excludeSession: Long): List<SetEntry>

    @Query(
        """SELECT e.sessionId, s.startedAt, e.weight, e.reps FROM set_entries e
           JOIN workout_sessions s ON s.id = e.sessionId
           WHERE e.exerciseId = :exerciseId AND e.done = 1 AND s.endedAt IS NOT NULL
           ORDER BY s.startedAt""",
    )
    fun exerciseHistory(exerciseId: Long): Flow<List<SetWithTime>>

    @Query(
        """SELECT e.sessionId, s.startedAt, e.weight, e.reps FROM set_entries e
           JOIN workout_sessions s ON s.id = e.sessionId
           WHERE e.exerciseId = :exerciseId AND e.done = 1 AND s.endedAt IS NOT NULL AND s.id != :excludeSession""",
    )
    suspend fun exerciseHistoryExcept(exerciseId: Long, excludeSession: Long): List<SetWithTime>
}

object GymMath {
    /** Epley estimated one-rep max. */
    fun e1rm(weight: Double, reps: Int): Double = if (reps <= 0) 0.0 else if (reps == 1) weight else weight * (1 + reps / 30.0)

    /** Plates per side for [target] kg on a [bar] kg bar, greedy with standard plates. */
    fun plates(target: Double, bar: Double = 20.0, available: List<Double> = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)): List<Double>? {
        var perSide = (target - bar) / 2
        if (perSide < -1e-9) return null
        val out = mutableListOf<Double>()
        for (p in available) while (perSide + 1e-9 >= p) { out += p; perSide -= p }
        return if (perSide > 1e-6) null else out
    }

    fun fmt(w: Double): String = if (w % 1.0 == 0.0) w.toLong().toString() else "%.2f".format(w).trimEnd('0').trimEnd('.')
}
