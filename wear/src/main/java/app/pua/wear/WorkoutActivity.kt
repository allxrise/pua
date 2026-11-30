package app.pua.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private const val PATH_STATE = "/pua/workout"
private const val PATH_SET_DONE = "/pua/set_done"
private const val PATH_SKIP_REST = "/pua/skip_rest"

/** Live workout on the wrist: next set, progress, rest countdown, and "Done set". */
class WorkoutActivity : ComponentActivity() {
    private var state by mutableStateOf<Map<String, String>>(emptyMap())

    private val listener = DataClient.OnDataChangedListener { events ->
        events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == PATH_STATE }.forEach { e ->
            state = DataMapItem.fromDataItem(e.dataItem).dataMap.let { m -> m.keySet().associateWith { m.getString(it) ?: "" } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Screen(state, ::send) } }
    }

    override fun onResume() {
        super.onResume()
        val data = Wearable.getDataClient(this)
        data.addListener(listener)
        data.dataItems.addOnSuccessListener { items ->
            items.firstOrNull { it.uri.path == PATH_STATE }?.let { item ->
                state = DataMapItem.fromDataItem(item).dataMap.let { m -> m.keySet().associateWith { m.getString(it) ?: "" } }
            }
            items.release()
        }
    }

    override fun onPause() {
        Wearable.getDataClient(this).removeListener(listener)
        super.onPause()
    }

    private suspend fun send(path: String) {
        val nodes = Wearable.getNodeClient(this).connectedNodes.await()
        nodes.forEach { Wearable.getMessageClient(this).sendMessage(it.id, path, ByteArray(0)).await() }
    }
}

@Composable
private fun Screen(state: Map<String, String>, send: suspend (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    val active = state["active"] == "1"
    val restEnd = state["restEndsAt"]?.toLongOrNull() ?: 0L
    val resting = restEnd > now

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        if (!active) {
            Text("No workout running", textAlign = TextAlign.Center)
            Text("Start one on your phone", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            return@Column
        }
        Text(state["progress"].orEmpty(), style = MaterialTheme.typography.labelSmall)
        if (resting) {
            val left = (restEnd - now) / 1000
            Text("Rest %d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.displaySmall)
            Button(onClick = { scope.launch { send(PATH_SKIP_REST) } }) { Text("Skip") }
        } else {
            Text(state["exercise"].orEmpty(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(state["set"].orEmpty(), style = MaterialTheme.typography.displaySmall)
            if (state["set"].orEmpty().isNotEmpty()) Button(onClick = { scope.launch { send(PATH_SET_DONE) } }) { Text("Done set") }
        }
    }
}
