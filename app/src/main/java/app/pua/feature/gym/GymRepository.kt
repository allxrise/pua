package app.pua.feature.gym

import kotlinx.coroutines.flow.Flow

data class PersonalRecord(val exercise: String, val weight: Double, val reps: Int, val e1rm: Double)

class GymRepository(
    private val dao: GymDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val exercises: Flow<List<Exercise>> = dao.exercises()
    val routines: Flow<List<Routine>> = dao.routines()
    val allRoutineItems: Flow<List<RoutineItem>> = dao.allRoutineItems()
    val activeSession: Flow<WorkoutSession?> = dao.activeSession()
    val history: Flow<List<SessionSummary>> = dao.history()

    fun sets(sessionId: Long) = dao.sets(sessionId)
    fun session(sessionId: Long) = dao.observeSession(sessionId)
    fun routineItems(routineId: Long) = dao.routineItems(routineId)
    fun exerciseHistory(exerciseId: Long) = dao.exerciseHistory(exerciseId)
    suspend fun exercise(id: Long) = dao.exercise(id)
    suspend fun routine(id: Long) = dao.routine(id)
    suspend fun lastSets(exerciseId: Long, excludeSession: Long) = dao.lastSets(exerciseId, excludeSession)

    suspend fun seedIfEmpty() {
        if (dao.exerciseCount() == 0) dao.insertExercises(SEED_EXERCISES)
    }

    /** Finds an exercise by name or creates a custom one. */
    suspend fun exerciseNamed(name: String): Exercise {
        val n = name.trim()
        dao.exerciseByName(n)?.let { return it }
        val id = dao.upsertExercise(Exercise(name = n, custom = true))
        return dao.exercise(id)!!
    }

    // --- Routines
    suspend fun saveRoutine(r: Routine): Long = if (r.id == 0L) dao.upsertRoutine(r) else r.id.also { dao.upsertRoutine(r) }
    suspend fun deleteRoutine(r: Routine) { dao.deleteRoutineItems(r.id); dao.deleteRoutine(r) }
    suspend fun addToRoutine(routineId: Long, exerciseId: Long) {
        val pos = dao.routineItemsNow(routineId).size
        dao.upsertRoutineItem(RoutineItem(routineId = routineId, exerciseId = exerciseId, position = pos))
    }
    suspend fun updateRoutineItem(i: RoutineItem) { dao.upsertRoutineItem(i) }
    suspend fun removeRoutineItem(i: RoutineItem) { dao.deleteRoutineItem(i) }

    // --- Sessions
    /** Starts a workout. From a routine, sets are pre-filled with last time's weights. */
    suspend fun start(routine: Routine?): Long {
        val sessionId = dao.upsertSession(WorkoutSession(routineId = routine?.id, name = routine?.name ?: "Workout", startedAt = clock()))
        routine?.let { r ->
            dao.routineItemsNow(r.id).forEachIndexed { order, item -> addExerciseSets(sessionId, item.exerciseId, order, item.sets, item.reps) }
        }
        return sessionId
    }

    suspend fun addExercise(sessionId: Long, exerciseId: Long) {
        val order = (dao.setsNow(sessionId).maxOfOrNull { it.exerciseOrder } ?: -1) + 1
        addExerciseSets(sessionId, exerciseId, order, sets = 3, reps = 8)
    }

    private suspend fun addExerciseSets(sessionId: Long, exerciseId: Long, order: Int, sets: Int, reps: Int) {
        val last = dao.lastSets(exerciseId, sessionId)
        val count = maxOf(sets, last.size)
        repeat(count) { i ->
            val prev = last.getOrNull(i) ?: last.lastOrNull()
            dao.upsertSet(SetEntry(sessionId = sessionId, exerciseId = exerciseId, exerciseOrder = order, setIndex = i,
                weight = prev?.weight ?: 20.0, reps = prev?.reps ?: reps))
        }
    }

    suspend fun addSet(sessionId: Long, exerciseId: Long) {
        val existing = dao.setsNow(sessionId).filter { it.exerciseId == exerciseId }
        val last = existing.lastOrNull() ?: return
        dao.upsertSet(last.copy(id = 0, setIndex = last.setIndex + 1, done = false, completedAt = null))
    }

    suspend fun updateSet(s: SetEntry) { dao.upsertSet(s) }
    suspend fun removeSet(s: SetEntry) { dao.deleteSet(s) }

    suspend fun removeExercise(sessionId: Long, exerciseId: Long) {
        dao.setsNow(sessionId).filter { it.exerciseId == exerciseId }.forEach { dao.deleteSet(it) }
    }

    /** Toggles a set; returns true when it just became done (caller starts the rest timer). */
    suspend fun toggleDone(s: SetEntry): Boolean {
        val done = !s.done
        dao.upsertSet(s.copy(done = done, completedAt = if (done) clock() else null))
        return done
    }

    /** Ends the workout, drops unfinished sets, and returns the PRs set in it. */
    suspend fun finish(sessionId: Long): List<PersonalRecord> {
        val session = dao.session(sessionId) ?: return emptyList()
        dao.deleteUndoneSets(sessionId)
        val sets = dao.setsNow(sessionId)
        if (sets.isEmpty()) {
            dao.deleteSession(session)
            return emptyList()
        }
        dao.upsertSession(session.copy(endedAt = clock()))
        return sets.groupBy { it.exerciseId }.mapNotNull { (exId, list) ->
            val best = list.maxBy { GymMath.e1rm(it.weight, it.reps) }
            val bestE = GymMath.e1rm(best.weight, best.reps)
            val before = dao.exerciseHistoryExcept(exId, sessionId).maxOfOrNull { GymMath.e1rm(it.weight, it.reps) } ?: 0.0
            if (bestE > before + 1e-6 && before > 0) {
                PersonalRecord(dao.exercise(exId)?.name ?: "?", best.weight, best.reps, bestE)
            } else null
        }
    }

    suspend fun discard(sessionId: Long) {
        dao.session(sessionId)?.let { s -> dao.setsNow(sessionId).forEach { dao.deleteSet(it) }; dao.deleteSession(s) }
    }

    suspend fun deleteSession(sessionId: Long) = discard(sessionId)
}
