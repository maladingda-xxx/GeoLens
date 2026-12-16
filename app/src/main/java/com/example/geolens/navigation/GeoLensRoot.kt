package com.example.geolens.navigation

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.spring
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalView
import androidx.activity.compose.LocalActivity
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CancellationException
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelProvider
import com.example.geolens.AppGraph
import com.example.geolens.domain.preferences.Appearance
import com.example.geolens.domain.Failure
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.domain.Outcome
import com.example.geolens.feature.explore.*
import com.example.geolens.feature.explore.ExploreScreen
import com.example.geolens.feature.explore.ExploreViewModel
import com.example.geolens.feature.lens.LensScreen
import com.example.geolens.feature.lens.LensViewModel
import com.example.geolens.feature.lens.StoreLensImageInput
import com.example.geolens.feature.map.RecordingPhase
import com.example.geolens.feature.map.MapScreen
import com.example.geolens.feature.map.MapViewModel
import com.example.geolens.feature.museum.DiscoveryDetailScreen
import com.example.geolens.feature.museum.MuseumScreen
import com.example.geolens.feature.museum.GalleryTransition
import com.example.geolens.feature.museum.MuseumViewModel
import com.example.geolens.feature.museum.SaveDiscoverySheet
import com.example.geolens.feature.profile.*
import com.example.geolens.feature.profile.ProfileScreen
import com.example.geolens.feature.profile.ProfileViewModel
import com.example.geolens.feature.timeline.TimelineScreen
import com.example.geolens.feature.timeline.TimelineViewModel
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*
import com.example.geolens.ui.theme.FieldTheme
import kotlinx.coroutines.launch

private class SimpleFactory<VM : ViewModel>(private val create: () -> VM) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
}

@Composable
fun GeoLensRoot(graph: AppGraph, modifier: Modifier = Modifier) {
    val owner = LocalLifecycleOwner.current
    var nav by rememberSaveable(stateSaver = listSaver<NavState, String>(
        save = { it.encode() }, restore = { NavState.restore(it) },
    )) { mutableStateOf(NavState.start()) }
    val lensVm: LensViewModel = viewModel(key = "lens", factory = SimpleFactory {
        LensViewModel(StoreLensImageInput(graph.draftImages), graph.draftImages, graph.mockAi, graph.onlineAi, graph.gateway, graph.localAi)
    })
    val museumVm: MuseumViewModel = viewModel(key = "museum", factory = SimpleFactory { MuseumViewModel(graph.discoveries) })
    val exploreVm: ExploreViewModel = viewModel(key = "explore", factory = SimpleFactory {
        ExploreViewModel(graph.missions, graph.localMissions, graph.discoveries, graph.preferences, graph.gateway, graph.missionGateway)
    })
    val mapVm: MapViewModel = viewModel(key = "map", factory = SimpleFactory {
        MapViewModel(graph.discoveries, graph.tracks, graph.location, graph.locationFeed)
    })
    val profileVm: ProfileViewModel = viewModel(key = "profile", factory = SimpleFactory {
        ProfileViewModel(graph.preferences, graph.gateway, graph.missions)
    })
    val profile by profileVm.state.collectAsStateWithLifecycle()
    val mapState by mapVm.state.collectAsStateWithLifecycle()
    val lensState by lensVm.state.collectAsStateWithLifecycle()
    var saveSession by remember { mutableStateOf<ObservationSession?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            graph.discoveries.retryMediaCleanup()
            graph.discoveries.cleanupOrphans()
        }
    }

    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) mapVm.onAppBackground() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    var returnTab by rememberSaveable { mutableStateOf(Tab.EXPLORE) }
    fun selectTab(tab: Tab) {
        if (tab == Tab.LENS && nav.selectedTab != Tab.LENS) returnTab = nav.selectedTab
        nav = nav.select(tab)
    }

    val dark = when (profile.preferences.appearance) {
        Appearance.LIGHT -> false
        Appearance.DARK -> true
        Appearance.SYSTEM -> isSystemInDarkTheme()
    }
    FieldTheme(darkTheme = dark, reduceMotion = profile.preferences.reduceMotion) {
        val pages = rememberSaveableStateHolder()
        val reduced = LocalReducedMotion.current
        val haptic = LocalHapticFeedback.current
        var savedNotice by remember { mutableStateOf<Pair<com.example.geolens.domain.RecordId, String>?>(null) }
        LaunchedEffect(savedNotice, nav.active) {
            val saved = savedNotice ?: return@LaunchedEffect
            if (nav.active == Route.Discovery(saved.first)) kotlinx.coroutines.delay(4800)
            savedNotice = null
        }
        val explore by exploreVm.state.collectAsStateWithLifecycle()
        val tasks = { nav = nav.open(Route.Tasks) }
        val museum = { favorites: Boolean ->
            museumVm.filterCategory(null)
            museumVm.showFavorites(favorites)
            nav = nav.select(Tab.MUSEUM)
        }
        val achievements = { nav = nav.open(Route.Achievements) }
        val back = { nav = nav.back() }
        val openLens: () -> Unit = { selectTab(Tab.LENS) }
        val active = nav.active
        val missionId = (active as? Route.LensForMission)?.missionId
        val holderKeys = nav.encode()
        DisposableEffect(active) {
            onDispose {
                if (active !is Route.Root && active.encode() !in nav.encode()) pages.removeState(active.encode())
            }
        }
        val root = (active as? Route.Root)?.tab
        if (root == Tab.MAP || (root == Tab.EXPLORE && !com.example.geolens.BuildConfig.LAB)) {
            androidx.lifecycle.compose.LifecycleResumeEffect(root) {
                mapVm.refreshIfPermitted()
                onPauseOrDispose { }
            }
        }
        val camera = (root == Tab.LENS || active is Route.LensForMission) && lensState.session?.analysis == null
        val timeline = active is Route.SampleTimeline || active is Route.SessionTimeline || active is Route.SavedTimeline
        val hideBar = (camera || timeline) && mapState.phase == RecordingPhase.IDLE
        val immersive = camera || root == Tab.EXPLORE || root == Tab.MAP
        val leaveCamera = { selectTab(returnTab) }
        val drag = remember(active) { Animatable(0f) }
        PredictiveBackHandler(enabled = nav.canGoBack || (camera && root == Tab.LENS)) { events ->
            try {
                events.collect { if (!reduced) drag.snapTo(it.progress) }
                if (nav.canGoBack) back() else leaveCamera()
            } catch (cancel: CancellationException) {
                scope.launch { drag.animateTo(0f, spring(.9f, 650f)) }
                throw cancel
            }
        }
        val view = LocalView.current
        val window = LocalActivity.current?.window
        val lightStatus = !dark && !camera && root != Tab.EXPLORE
        SideEffect {
            window?.let {
                WindowCompat.getInsetsController(it, view).apply {
                    isAppearanceLightStatusBars = lightStatus
                    isAppearanceLightNavigationBars = !dark && !camera
                }
            }
        }
        // Record only the page. The dock sits in a separate Scaffold slot, outside its own backdrop.
        val backdrop = if (root == Tab.EXPLORE && android.os.Build.VERSION.SDK_INT >= 31 &&
            view.isHardwareAccelerated) rememberGraphicsLayer() else null
        val page = if (backdrop == null) Modifier else Modifier.drawWithContent {
            backdrop.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop)
        }
        Scaffold(
            modifier = modifier.fillMaxSize().imePadding(),
            bottomBar = {
                if (!hideBar) GeoLensBottomBar(nav.selectedTab, mapState.phase, backdrop,
                    onSelect = ::selectTab, onStopRecording = mapVm::stop)
            },
        ) { padding ->
            val motion = remember(active, reduced) { Animatable(if (reduced) 1f else 0f) }
            LaunchedEffect(motion) {
                if (!reduced) motion.animateTo(1f, if (root == null || camera) spring(.92f, 490f) else tween(155))
            }
            val inset = padding.calculateBottomPadding()
            val underDock = root == Tab.EXPLORE || root == Tab.MAP
            Box(page.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(top = if (immersive) 0.dp else padding.calculateTopPadding(),
                    bottom = if (underDock || hideBar) 0.dp else inset).fillMaxSize(),
                contentAlignment = Alignment.TopCenter) {
                if (nav.selectedTab == Tab.MUSEUM && (root == Tab.MUSEUM || active is Route.Discovery)) {
                    val frame = Modifier.widthIn(max = 680.dp).fillMaxSize().graphicsLayer {
                        translationX = size.width * .3f * drag.value
                    }
                    GalleryTransition((active as? Route.Discovery)?.id, grid = {
                        pages.SaveableStateProvider(Route.Root(Tab.MUSEUM).encode()) {
                            MuseumScreen(museumVm, onOpen = { nav = nav.open(Route.Discovery(it)) },
                                onLens = openLens, modifier = frame)
                        }
                    }, detail = { id ->
                        pages.SaveableStateProvider(Route.Discovery(id).encode()) {
                            DiscoveryDetailScreen(museumVm, id, onBack = { if (nav.active == Route.Discovery(id)) back() },
                                onTimeline = { nav = nav.open(Route.SavedTimeline(id)) },
                                onMap = { selectTab(Tab.MAP) }, modifier = frame)
                        }
                    })
                } else pages.SaveableStateProvider(holderKeys.last()) {
                    val contentModifier = Modifier.widthIn(max = 680.dp).fillMaxSize().graphicsLayer {
                        val remaining = 1f - motion.value
                        alpha = 1f - .28f * remaining
                        translationX = size.width * (if (root == null && !camera) .13f * remaining else 0f) +
                            (if (camera) 0f else size.width * .3f * drag.value)
                        translationY = if (camera) size.height * (.12f * remaining + .42f * drag.value) else 0f
                    }
                    when (val route = active) {
                        is Route.Root -> when (route.tab) {
                            Tab.EXPLORE -> ExploreScreen(exploreVm, openLens, museum, tasks,
                                { nav = nav.open(Route.SampleTimeline(it)) }, achievements, contentModifier,
                                inset, museumVm, mapVm, { park ->
                                    mapVm.focusPark(park)
                                    selectTab(Tab.MAP)
                                }) { nav = nav.open(Route.Discovery(it)) }
                            Tab.MAP -> MapScreen(mapVm, graph.preferences, onDiscovery = { nav = nav.open(Route.MapDiscovery(it)) },
                                modifier = contentModifier, dock = inset, museum = museumVm)
                            Tab.LENS -> LensScreen(graph, lensVm,
                                onTimeline = { nav = nav.open(Route.SessionTimeline(it.id)) },
                                onSave = { saveSession = it }, modifier = contentModifier, onClose = leaveCamera)
                            Tab.MUSEUM -> Unit // Handled by GalleryTransition above.
                            Tab.PROFILE -> ProfileScreen(profileVm, explore.stats(), museum, tasks, achievements,
                                { nav = nav.open(Route.Settings) }, contentModifier)
                        }
                        Route.Tasks, is Route.Mission -> TasksScreen(exploreVm, (route as? Route.Mission)?.id,
                            onBack = back, onMap = { nav = nav.select(Tab.MAP) },
                            onOpen = { nav = nav.open(Route.Mission(it)) },
                            onLens = { nav = nav.open(Route.LensForMission(it)) },
                            onDiscovery = { nav = nav.open(Route.Discovery(it)) }, modifier = contentModifier)
                        is Route.LensForMission -> LensScreen(graph, lensVm,
                            onTimeline = { nav = nav.open(Route.SessionTimeline(it.id)) },
                            onSave = { saveSession = it }, modifier = contentModifier,
                            missionId = missionId, onBack = back)
                        is Route.Discovery, is Route.MapDiscovery -> {
                            val id = if (route is Route.Discovery) route.id else (route as Route.MapDiscovery).id
                            DiscoveryDetailScreen(museumVm, id, onBack = back,
                                onTimeline = { nav = nav.open(Route.SavedTimeline(id)) },
                                onMap = { nav = nav.select(Tab.MAP) }, modifier = contentModifier,
                                savedNotice = savedNotice?.takeIf { it.first == id }?.second)
                        }
                        is Route.SessionTimeline -> TimelineHost(graph, session = lensState.session?.takeIf { it.id == route.id },
                            sampleId = null, savedId = null, onBack = back, modifier = contentModifier)
                        is Route.SavedTimeline -> TimelineHost(graph, session = null, sampleId = null, savedId = route.id,
                            onBack = back, modifier = contentModifier)
                        is Route.SampleTimeline -> TimelineHost(graph, session = null, sampleId = route.id, savedId = null,
                            onBack = back, modifier = contentModifier)
                        Route.Achievements -> AchievementsScreen(profile, back, contentModifier)
                        Route.Settings -> SettingsScreen(profileVm, back, contentModifier)
                    }
                }
            }
        }
        saveSession?.let { session ->
            SaveDiscoverySheet(session, graph.discoveries, graph.draftImages, graph.location,
                onSaved = { id ->
                    saveSession = null
                    val missionId = session.originMissionId
                    scope.launch {
                        val message = if (missionId == null) "已保存到自然图鉴" else {
                            when (val result = graph.missions.link(missionId, id)) {
                                is Outcome.Success -> {
                                    if (!reduced) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    "任务已完成，发现已记入图鉴"
                                }
                                is Outcome.Error -> if (result.reason == Failure.INVALID_INPUT)
                                    "已保存，类别或来源不符合任务条件" else "已保存，未能关联任务。请在任务中重试"
                            }
                        }
                        savedNotice = id to message
                    }
                    nav = nav.open(Route.Discovery(id))
                }, onDismiss = { saveSession = null })
        }
    }
}

@Composable
private fun TimelineHost(
    graph: AppGraph, session: ObservationSession?, sampleId: String?, savedId: com.example.geolens.domain.RecordId?,
    onBack: () -> Unit, modifier: Modifier = Modifier,
) {
    if (session == null && sampleId == null && savedId == null) {
        Column(modifier.padding(20.dp)) {
            BackLink(onBack)
            Text("找不到当前观察会话。可以回到镜头重新分析。", style = MaterialTheme.typography.titleLarge)
        }
        return
    }
    val key = when {
        savedId != null -> "saved-$savedId"
        session != null -> "session-${session.id}"
        else -> "sample-$sampleId"
    }
    val vm: TimelineViewModel = viewModel(key = key, factory = SimpleFactory {
        TimelineViewModel(session, sampleId, null, savedId, graph.discoveries, graph.evolutionCatalog, graph.evolutionGateway, graph.gateway)
    })
    val timelineState by vm.state.collectAsStateWithLifecycle()
    val lensVm: LensViewModel = viewModel(key = "lens", factory = SimpleFactory {
        LensViewModel(StoreLensImageInput(graph.draftImages), graph.draftImages, graph.mockAi, graph.onlineAi, graph.gateway, graph.localAi)
    })
    LaunchedEffect(timelineState.evolution, session) {
        val evolution = timelineState.evolution
        if (session != null && evolution != null) lensVm.attachEvolution(evolution)
    }
    val photo by produceState<java.io.File?>(null, key) {
        if (session != null) {
            value = (graph.draftImages.findDraft(session.draftMediaId) as? Outcome.Success)?.value
        } else if (savedId != null) {
            val record = (graph.discoveries.get(savedId) as? Outcome.Success)?.value
            value = record?.let { graph.discoveries.mediaFile(it.mediaId) }
        }
    }
    TimelineScreen(vm, onBack, modifier, photo)
}
