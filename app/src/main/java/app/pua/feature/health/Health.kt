package app.pua.feature.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Optional Health Connect link: workouts out, steps in. Every call is a no-op without permission. */
class Health(private val context: Context) {
    val permissions = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
    )

    val available: Boolean get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    fun permissionContract() = PermissionController.createRequestPermissionResultContract()

    suspend fun granted(): Set<String> = if (!available) emptySet() else runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())

    /** Saves a finished workout as a strength-training session. */
    suspend fun recordWorkout(title: String, startMs: Long, endMs: Long) {
        if (HealthPermission.getWritePermission(ExerciseSessionRecord::class) !in granted()) return
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(startMs)
        val end = Instant.ofEpochMilli(endMs.coerceAtLeast(startMs + 60_000))
        runCatching {
            client.insertRecords(listOf(ExerciseSessionRecord(
                startTime = start, startZoneOffset = zone.rules.getOffset(start),
                endTime = end, endZoneOffset = zone.rules.getOffset(end),
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
                title = title,
                metadata = Metadata.manualEntry(),
            )))
        }.onFailure { Log.w("PuaHealth", "insert failed", it) }
    }

    /** Today's steps, or null when not connected. */
    suspend fun stepsToday(): Long? {
        if (HealthPermission.getReadPermission(StepsRecord::class) !in granted()) return null
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()
        return runCatching {
            client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, Instant.now())))[StepsRecord.COUNT_TOTAL]
        }.getOrNull()
    }
}
