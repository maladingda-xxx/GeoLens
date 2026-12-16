package com.example.geolens.feature.map

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.AMap
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.LatLng
import com.example.geolens.data.location.Park
import com.example.geolens.domain.RecordId
import com.example.geolens.feature.explore.PositionStatus
import com.example.geolens.feature.museum.MuseumViewModel
import com.example.geolens.ui.*
import kotlinx.coroutines.delay

@Composable
internal fun AmapPane(
    state: MapUiState, museum: MuseumViewModel, onDiscovery: (RecordId) -> Unit,
    onPark: (Park?) -> Unit, locate: () -> Unit, offline: () -> Unit, modifier: Modifier,
) {
    var attempt by remember { mutableIntStateOf(0) }
    key(attempt) {
        val context = LocalContext.current
        val browser = LocalUriHandler.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var layers by remember { mutableStateOf<AmapLayers?>(null) }
        var failed by remember { mutableStateOf(false) }
        var slow by remember { mutableStateOf(false) }
        var satellite by rememberSaveable { mutableStateOf(false) }
        var place by remember(state.cameraRevision, state.selectedTrackId, state.recordingId) {
            mutableStateOf<Place?>(null)
        }
        var search by remember { mutableStateOf<LatLng?>(null) }
        val selectRecord by rememberUpdatedState(onDiscovery)
        val selectPark by rememberUpdatedState(onPark)
        val tap by rememberUpdatedState<(Any?) -> Unit> { item ->
            when (item) {
                is RecordId -> selectRecord(item)
                is Park -> selectPark(item)
                is Place -> place = item
            }
        }
        Box(modifier.clipToBounds().background(palette.surfaceVariant)) {
            if (!failed) {
                var view by remember { mutableStateOf<TextureMapView?>(null) }
                AndroidView(modifier = Modifier.fillMaxSize().semantics {
                    contentDescription = "高德地图，" + state.points.size + " 个轨迹点，" + state.discoveries.size + " 处发现"
                }, factory = { activity ->
                    val container = android.widget.FrameLayout(activity)
                    try {
                        enableMapServices(activity.applicationContext)
                        val native = TextureMapView(activity)
                        view = native
                        native.onCreate(null)
                        val overlays = AmapLayers(activity.applicationContext, checkNotNull(native.map))
                        overlays.map.setOnMarkerClickListener { marker -> tap(marker.getObject()); true }
                        overlays.map.setOnMapLoadedListener {
                            if (view === native) layers = overlays
                        }
                        container.addView(native)
                    } catch (_: Exception) {
                        failed = true
                    } catch (_: LinkageError) {
                        failed = true
                    }
                    container
                })
                DisposableEffect(lifecycle) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> view?.onResume()
                            Lifecycle.Event.ON_PAUSE -> view?.onPause()
                            else -> Unit
                        }
                    }
                    lifecycle.addObserver(observer)
                    onDispose {
                        lifecycle.removeObserver(observer)
                        val native = view
                        view = null
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) native?.onPause()
                        native?.onDestroy()
                    }
                }
                LaunchedEffect(layers) {
                    if (layers == null) {
                        delay(12000)
                        slow = true
                    }
                }
            }
            val active = layers
            if (active != null) {
                LaunchedEffect(active, satellite) {
                    active.map.mapType = if (satellite) AMap.MAP_TYPE_SATELLITE else AMap.MAP_TYPE_NORMAL
                }
                LaunchedEffect(active) { active.showParks() }
                LaunchedEffect(active, state.discoveries) { active.showDiscoveries(state.discoveries, museum) }
                LaunchedEffect(active, state.segments) { active.showRoute(state.segments) }
                LaunchedEffect(active, state.current) { active.showFix(state.current) }
                LaunchedEffect(active, state.park, place) { active.highlight(state.park, place) }
                LaunchedEffect(active, state.cameraRevision, state.current != null, state.recordingId,
                    state.selectedTrackId, place, state.discoveries.isEmpty() && state.current == null) {
                    active.focus(state, place)
                }
                search?.let { center ->
                    AmapSearch(center, { place = it; search = null }, { search = null })
                }
            } else {
                Surface(Modifier.align(Alignment.Center), shape = MaterialTheme.shapes.large) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (failed || slow) {
                            Text(if (failed) "高德地图初始化失败" else "地图加载较慢，请检查网络")
                            Link("重新加载", { attempt++ })
                        } else Text("正在加载高德地图…")
                    }
                }
            }

            Column(Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(shape = MaterialTheme.shapes.large, shadowElevation = 3.dp) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Link("切换离线", offline, Mark.Layers)
                        if (active != null) {
                            Link(if (satellite) "街道图" else "卫星图", { satellite = !satellite })
                            Link("搜周边", { search = active.map.cameraPosition?.target })
                            IconButton(locate, enabled = !state.locating,
                                modifier = Modifier.semantics { contentDescription = "定位到我" }) {
                                Glyph(Mark.Locate, 22.dp, palette.primary, filled = true)
                            }
                        }
                    }
                }
                if (state.locating || state.positionError != null) {
                    Surface(shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(10.dp)) { PositionStatus(state) }
                    }
                }
                val park = state.park
                val destination = place ?: if (park != null && active != null)
                    Place(park.name, active.project(park.point), "UNESCO 园区参考点，出发前请核对入口") else null
                if (destination != null) {
                    Surface(shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(horizontal = 14.dp).padding(top = 10.dp)) {
                            Text(destination.name, style = type.titleMedium, maxLines = 1)
                            if (destination.address.isNotBlank()) Note(destination.address)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Link("高德导航", { goToPlace(context, destination) }, Mark.Locate)
                                if (place == null && park != null) {
                                    Link("园区资料", { runCatching { browser.openUri(park.url) } })
                                }
                                Link("退出查看", { if (place != null) place = null else onPark(null) })
                            }
                        }
                    }
                }
            }
        }
    }
}
