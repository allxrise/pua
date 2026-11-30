package app.pua.feature.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.pua.ui.components.BottomActions
import app.pua.ui.components.SimpleTopBar
import app.pua.ui.touch.SafeAlertDialog
import app.pua.ui.touch.safeScaffoldInsets
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polygon
import kotlin.coroutines.resume

private val RADII = listOf(100f, 150f, 250f, 500f, 1000f)

/**
 * Pick a place: search an address, use the current location, or drag the map under the
 * centre pin. The map fills the middle so it can be dragged from its touchable left side.
 */
@Composable
fun PlaceEditorScreen(repo: RemindersRepository, placeId: Long?, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val name = rememberTextFieldState()
    val query = rememberTextFieldState()
    var center by remember { mutableStateOf(GeoPoint(41.0082, 28.9784)) }
    var radius by remember { mutableFloatStateOf(150f) }
    var existing by remember { mutableStateOf<Place?>(null) }
    var results by remember { mutableStateOf<List<Address>>(emptyList()) }
    var map by remember { mutableStateOf<MapView?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    fun moveTo(p: GeoPoint, zoom: Double? = null) {
        center = p
        map?.controller?.let { c -> zoom?.let { c.setZoom(it) }; c.animateTo(p) }
    }

    LaunchedEffect(placeId) {
        val p = placeId?.let { repo.place(it) } ?: return@LaunchedEffect
        existing = p
        name.setTextAndPlaceCursorAtEnd(p.name)
        radius = p.radiusM
        moveTo(GeoPoint(p.lat, p.lng), 17.0)
    }

    @SuppressLint("MissingPermission")
    fun locateMe() = scope.launch {
        status = "Finding you…"
        val loc = runCatching {
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
        }.getOrNull()
        status = if (loc == null) "Couldn't get your location" else null
        loc?.let { moveTo(GeoPoint(it.latitude, it.longitude), 17.5) }
    }

    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) locateMe()
    }

    fun search() = scope.launch {
        val q = query.text.toString().trim()
        if (q.isEmpty()) return@launch
        results = geocode(Geocoder(context), q)
        if (results.isEmpty()) status = "No results for “$q”"
    }

    Scaffold(
        contentWindowInsets = safeScaffoldInsets(),
        topBar = { SimpleTopBar(if (placeId == null) "New place" else "Edit place", onBack) },
        bottomBar = {
            BottomActions {
                Button(
                    enabled = name.text.isNotBlank(),
                    onClick = {
                        scope.launch {
                            val base = existing ?: Place(name = "", lat = 0.0, lng = 0.0)
                            repo.savePlace(base.copy(name = name.text.toString().trim(), lat = center.latitude, lng = center.longitude, radiusM = radius))
                            onBack()
                        }
                    },
                ) { Text("Save") }
                if (existing != null) OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete") }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(state = name, label = { Text("Name (e.g. Home, Gym)") }, lineLimits = TextFieldLineLimits.SingleLine, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = ::search) { Text("Search") }
                OutlinedTextField(state = query, placeholder = { Text("Address or place") }, lineLimits = TextFieldLineLimits.SingleLine, modifier = Modifier.weight(1f))
            }
            if (results.isNotEmpty()) {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    LazyColumn(Modifier.heightIn(max = 200.dp)) {
                        items(results) { a ->
                            Text(
                                a.getAddressLine(0) ?: "${a.latitude}, ${a.longitude}",
                                modifier = Modifier.fillMaxWidth().clickable {
                                    moveTo(GeoPoint(a.latitude, a.longitude), 17.0)
                                    if (name.text.isBlank()) name.setTextAndPlaceCursorAtEnd(a.featureName ?: "")
                                    results = emptyList()
                                }.padding(12.dp),
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = {
                    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (fine) locateMe() else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Text("Use my location") }
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            // osmdroid's View draws outside its bounds unless clipped.
            Box(Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.large)) {
                OsmMap(
                    center = center,
                    radius = radius,
                    onReady = { map = it },
                    onCenterChange = { center = it },
                )
                // Fixed pin: the place is wherever the map centre is.
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp).align(Alignment.Center)) {}
            }
            Text("Radius", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RADII.forEach { r ->
                    FilterChip(selected = radius == r, onClick = { radius = r }, label = { Text(if (r >= 1000) "${(r / 1000).toInt()} km" else "${r.toInt()} m") })
                }
            }
        }
    }

    if (confirmDelete) {
        SafeAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = "Delete place?",
            text = "Open reminders for this place are deleted too.",
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    existing?.let { p -> scope.launch { repo.deletePlace(p); onBack() } }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

private suspend fun geocode(geocoder: Geocoder, q: String): List<Address> =
    if (Build.VERSION.SDK_INT >= 33) {
        suspendCancellableCoroutine { cont ->
            geocoder.getFromLocationName(q, 5, object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) = cont.resume(addresses)
                override fun onError(errorMessage: String?) = cont.resume(emptyList())
            })
        }
    } else {
        withContext(Dispatchers.IO) {
            @Suppress("DEPRECATION")
            runCatching { geocoder.getFromLocationName(q, 5).orEmpty() }.getOrDefault(emptyList())
        }
    }

@Composable
private fun OsmMap(
    center: GeoPoint,
    radius: Float,
    onReady: (MapView) -> Unit,
    onCenterChange: (GeoPoint) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val fill = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f).toArgb()
    val stroke = MaterialTheme.colorScheme.primary.toArgb()
    val circle = remember { Polygon() }

    val mapView = remember {
        Configuration.getInstance().apply {
            load(context, context.getSharedPreferences("osmdroid", 0))
            userAgentValue = context.packageName // required by the OSM tile usage policy
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(15.0)
            controller.setCenter(center)
            overlays.add(circle)
            addMapListener(object : MapListener {
                override fun onScroll(event: ScrollEvent?): Boolean {
                    (mapCenter as? GeoPoint)?.let(onCenterChange); return false
                }
                override fun onZoom(event: ZoomEvent?): Boolean = false
            })
        }.also(onReady)
    }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); mapView.onDetach() }
    }

    AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize(), update = {
        circle.points = Polygon.pointsAsCircle(center, radius.toDouble())
        circle.fillPaint.color = fill
        circle.outlinePaint.color = stroke
        circle.outlinePaint.strokeWidth = 3f
        it.invalidate()
    })
}
