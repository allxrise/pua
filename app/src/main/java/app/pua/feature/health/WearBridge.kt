package app.pua.feature.health

import app.pua.PuaApp
import app.pua.feature.gym.GymMath
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Phone side of the Wear OS companion. Publishes the live workout (next set + rest timer) as a
 * DataItem at [PATH_STATE]; the watch sends [PATH_SET_DONE] / [PATH_SKIP_REST] messages back.
 */
object WearBridge {
    const val PATH_STATE = "/pua/workout"
    const val PATH_SET_DONE = "/pua/set_done"
    const val PATH_SKIP_REST = "/pua/skip_rest"

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun start(app: PuaApp) {
        val data = Wearable.getDataClient(app)
        app.appScope.launch {
            app.gym.activeSession.flatMapLatest { s ->
                if (s == null) flowOf(null)
                else combine(app.gym.sets(s.id), app.gym.exercises, app.restTimer.endsAt) { sets, ex, rest ->
                    val next = sets.firstOrNull { !it.done }
                    mapOf(
                        "active" to "1",
                        "title" to s.name,
                        "exercise" to (next?.let { n -> ex.firstOrNull { it.id == n.exerciseId }?.name } ?: "All sets done"),
                        "set" to (next?.let { "${GymMath.fmt(it.weight)} kg × ${it.reps}" } ?: ""),
                        "progress" to "${sets.count { it.done }}/${sets.size}",
                        "restEndsAt" to (rest ?: 0L).toString(),
                    )
                }
            }.collect { state ->
                val req = PutDataMapRequest.create(PATH_STATE).apply {
                    dataMap.putString("active", if (state == null) "0" else "1")
                    state?.forEach { (k, v) -> dataMap.putString(k, v) }
                    dataMap.putLong("ts", System.currentTimeMillis()) // force a change event
                }.asPutDataRequest().setUrgent()
                runCatching { data.putDataItem(req) }
            }
        }
    }
}

class WearListener : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val app = applicationContext as PuaApp
        app.appScope.launch {
            when (event.path) {
                WearBridge.PATH_SET_DONE -> {
                    val s = app.gym.activeSession.first() ?: return@launch
                    val next = app.gym.sets(s.id).first().firstOrNull { !it.done } ?: return@launch
                    if (app.gym.toggleDone(next)) app.restTimer.start(90)
                }
                WearBridge.PATH_SKIP_REST -> app.restTimer.cancel()
            }
        }
    }
}

