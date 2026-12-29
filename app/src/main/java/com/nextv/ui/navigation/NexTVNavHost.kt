package com.nextv.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.nextv.feature.epg.EpgScreen
import com.nextv.feature.favorites.FavoritesScreen
import com.nextv.feature.home.HomeScreen
import com.nextv.feature.livetv.LiveTvScreen
import com.nextv.feature.search.SearchTorrentsScreen
import com.nextv.feature.settings.SettingsScreen
import com.nextv.feature.vod.MoviesScreen
import com.nextv.feature.vod.SeriesScreen
import com.nextv.feature.vod.VodDetailScreen
import com.nextv.player.PlaybackRequest
import com.nextv.ui.components.LocalIsPlayerOverlayActive
import com.nextv.ui.components.LocalIsRailFocused
import com.nextv.ui.components.LocalIsTabActive
import com.nextv.ui.components.LocalPlaybackReturnTick
import com.nextv.ui.components.NAVIGATION_RAIL_COLLAPSED_WIDTH
import com.nextv.ui.components.ShellStartupRoutePolicy
import kotlinx.serialization.Serializable

val ROUTE_RAIL_CONTENT_INSET_START = NAVIGATION_RAIL_COLLAPSED_WIDTH + 8.dp

/**
 * Empty base route for the secondary pushed-route [NavHost] (`VodDetail` & optional `Epg` Grid).
 * When active, the retained top-level tab underneath is immediately visible with zero teardown.
 */
@Serializable
internal data object SecondaryIdleRoute

/**
 * Pure-Kotlin state holder for lazy-mounted retained top-level tabs.
 * Only visited tabs are mounted; switching tabs never destroys prior Compose trees or ViewModels.
 */
class RetainedTabHostState(
    initialRoute: NexTVRoute = ShellStartupRoutePolicy.DEFAULT_START_ROUTE,
) {
    private val normalizedInitial = initialRoute.takeIf { it in TOP_LEVEL_ROUTES }
        ?: ShellStartupRoutePolicy.DEFAULT_START_ROUTE

    private var _activeTopLevelRoute by mutableStateOf(normalizedInitial)
    val activeTopLevelRoute: NexTVRoute
        get() = _activeTopLevelRoute

    private val _visitedRoutes = mutableStateListOf(normalizedInitial)
    val visitedRoutes: List<NexTVRoute>
        get() = _visitedRoutes

    fun selectTopLevel(route: NexTVRoute) {
        if (route !in TOP_LEVEL_ROUTES) return
        if (route !in _visitedRoutes) {
            _visitedRoutes.add(route)
        }
        _activeTopLevelRoute = route
    }

    fun isTabVisited(route: NexTVRoute): Boolean = route in _visitedRoutes

    fun isTabActive(
        route: NexTVRoute,
        hasSecondaryOverlay: Boolean = false,
    ): Boolean = !hasSecondaryOverlay && _activeTopLevelRoute == route

    companion object {
        val TOP_LEVEL_ROUTES: List<NexTVRoute> = NexTVNavItems.map { it.route }
    }
}

/**
 * Per-tab [ViewModelStoreOwner] delegating Hilt/default factories from the parent Activity
 * while keeping each top-level tab's ViewModels completely isolated and retained across hops.
 */
private class TabViewModelStoreOwner(
    private val parentOwner: ViewModelStoreOwner,
) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
    override val viewModelStore: ViewModelStore = ViewModelStore()

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = (parentOwner as? HasDefaultViewModelProviderFactory)?.defaultViewModelProviderFactory
            ?: ViewModelProvider.NewInstanceFactory()

    override val defaultViewModelCreationExtras: CreationExtras
        get() {
            val baseExtras = (parentOwner as? HasDefaultViewModelProviderFactory)?.defaultViewModelCreationExtras
                ?: CreationExtras.Empty
            return MutableCreationExtras(baseExtras).apply {
                set(VIEW_MODEL_STORE_OWNER_KEY, this@TabViewModelStoreOwner)
            }
        }

    fun clear() {
        viewModelStore.clear()
    }
}

/**
 * Per-tab [LifecycleOwner] that caps inactive tabs at [Lifecycle.State.CREATED] so `ON_RESUME`
 * observers only fire when the tab becomes visible, and transitions to `DESTROYED` on host dispose.
 */
private class TabLifecycleOwner(
    private val parentLifecycle: Lifecycle,
) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    private var isTabActive: Boolean = false
    private var isDisposed: Boolean = false

    private val parentObserver = LifecycleEventObserver { _, _ -> syncState() }

    init {
        parentLifecycle.addObserver(parentObserver)
        syncState()
    }

    override val lifecycle: Lifecycle
        get() = registry

    fun setActive(active: Boolean) {
        if (isTabActive == active) return
        isTabActive = active
        syncState()
    }

    fun dispose() {
        if (isDisposed) return
        isDisposed = true
        parentLifecycle.removeObserver(parentObserver)
        registry.currentState = Lifecycle.State.DESTROYED
    }

    private fun syncState() {
        if (isDisposed) return
        val parentState = parentLifecycle.currentState
        val targetState = when {
            parentState == Lifecycle.State.DESTROYED -> Lifecycle.State.DESTROYED
            isTabActive -> parentState
            parentState.isAtLeast(Lifecycle.State.CREATED) -> Lifecycle.State.CREATED
            else -> parentState
        }
        if (registry.currentState != targetState) {
            registry.currentState = targetState
        }
    }
}

/**
 * Pure per-route content inset applied strictly *inside* each destination
 * so screens keep their own X/Y anchor across tabs and overlays.
 */
fun contentInsetForRoute(route: NexTVRoute): PaddingValues = when (route) {
    NexTVRoute.Home,
    NexTVRoute.VodMovies,
    NexTVRoute.VodSeries,
    is NexTVRoute.VodDetail,
    -> PaddingValues(0.dp)
    NexTVRoute.LiveTv,
    NexTVRoute.Epg,
    -> PaddingValues(start = ROUTE_RAIL_CONTENT_INSET_START, top = 12.dp)
    NexTVRoute.SearchTorrents,
    NexTVRoute.Favorites,
    NexTVRoute.Settings,
    -> PaddingValues(start = ROUTE_RAIL_CONTENT_INSET_START, top = 46.dp)
}

@Composable
private fun RouteInsetContainer(
    route: NexTVRoute,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentInsetForRoute(route)),
    ) {
        content()
    }
}

@Composable
fun NexTVNavHost(
    tabHostState: RetainedTabHostState,
    secondaryNavController: NavHostController,
    hasSecondaryOverlay: Boolean,
    contentFocusRequesters: Map<NexTVRoute, FocusRequester>,
    railFocusRequesters: Map<NexTVRoute, FocusRequester>,
    detailContentFocusRequester: FocusRequester,
    epgContentFocusRequester: FocusRequester = remember { FocusRequester() },
    onNavigateToRoute: (NexTVRoute) -> Unit,
    onOpenEpgGrid: () -> Unit = {},
    onNavigateBackFromEpgGrid: () -> Unit = {},
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenVodDetailWithPicker: (tmdbId: Long, mediaType: String) -> Unit = onOpenVodDetail,
    onOpenStremioVodDetail: (stremioId: String, mediaType: String, addonId: String?) -> Unit = { _, _, _ -> },
    onOpenStremioVodDetailWithPicker: (stremioId: String, mediaType: String, addonId: String?) -> Unit = onOpenStremioVodDetail,
    onNavigateBack: () -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeTopLevelRoute = tabHostState.activeTopLevelRoute
    val visitedRoutes = tabHostState.visitedRoutes
    val parentViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current) {
        "NexTVNavHost requires a LocalViewModelStoreOwner"
    }
    val parentLifecycleOwner = LocalLifecycleOwner.current
    val parentIsPlayerOverlayActive = LocalIsPlayerOverlayActive.current
    val parentIsRailFocused = LocalIsRailFocused.current
    val parentPlaybackReturnTick = LocalPlaybackReturnTick.current

    Box(modifier = modifier.fillMaxSize()) {
        // Zero-teardown retained top-level host: measures & places ONLY the single active tab.
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                visitedRoutes.forEach { route ->
                    key(route) {
                        val isTabActive = tabHostState.isTabActive(
                            route = route,
                            hasSecondaryOverlay = hasSecondaryOverlay,
                        )
                        val tabViewModelStoreOwner = remember(parentViewModelStoreOwner) {
                            TabViewModelStoreOwner(parentViewModelStoreOwner)
                        }
                        DisposableEffect(tabViewModelStoreOwner) {
                            onDispose { tabViewModelStoreOwner.clear() }
                        }
                        val tabLifecycleOwner = remember(parentLifecycleOwner.lifecycle) {
                            TabLifecycleOwner(parentLifecycleOwner.lifecycle)
                        }
                        DisposableEffect(tabLifecycleOwner) {
                            onDispose { tabLifecycleOwner.dispose() }
                        }
                        LaunchedEffect(tabLifecycleOwner, isTabActive) {
                            tabLifecycleOwner.setActive(isTabActive)
                        }

                        var tabPlaybackReturnTick by remember { mutableIntStateOf(parentPlaybackReturnTick) }
                        if (isTabActive && tabPlaybackReturnTick != parentPlaybackReturnTick) {
                            tabPlaybackReturnTick = parentPlaybackReturnTick
                        }

                        val tabRailRequester = railFocusRequesters.getValue(route)
                        val tabContentRequester = contentFocusRequesters.getValue(route)

                        Box(
                            modifier = Modifier
                                .layoutId(route)
                                .fillMaxSize()
                                .focusProperties { canFocus = isTabActive },
                        ) {
                            CompositionLocalProvider(
                                LocalViewModelStoreOwner provides tabViewModelStoreOwner,
                                LocalLifecycleOwner provides tabLifecycleOwner,
                                LocalIsTabActive provides isTabActive,
                                LocalIsPlayerOverlayActive provides (parentIsPlayerOverlayActive || !isTabActive),
                                LocalIsRailFocused provides (parentIsRailFocused || !isTabActive),
                                LocalPlaybackReturnTick provides tabPlaybackReturnTick,
                            ) {
                                TopLevelTabContent(
                                    route = route,
                                    contentFocusRequester = tabContentRequester,
                                    railFocusRequester = tabRailRequester,
                                    onNavigateToRoute = onNavigateToRoute,
                                    onOpenEpgGrid = onOpenEpgGrid,
                                    onOpenVodDetail = onOpenVodDetail,
                                    onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
                                    onOpenStremioVodDetail = onOpenStremioVodDetail,
                                    onOpenStremioVodDetailWithPicker = onOpenStremioVodDetailWithPicker,
                                    onLaunchPlayback = onLaunchPlayback,
                                )
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val activeMeasurable = if (hasSecondaryOverlay) {
                null
            } else {
                measurables.firstOrNull { it.layoutId == activeTopLevelRoute }
            }
            val activePlaceable = activeMeasurable?.measure(constraints)
            layout(constraints.maxWidth, constraints.maxHeight) {
                activePlaceable?.placeRelative(0, 0)
            }
        }

        // Secondary pushed routes layered cleanly above the retained top-level host.
        NavHost(
            navController = secondaryNavController,
            startDestination = SecondaryIdleRoute,
            enterTransition = { fadeIn(animationSpec = tween(durationMillis = 120, delayMillis = 40)) },
            exitTransition = { fadeOut(animationSpec = tween(durationMillis = 80)) },
            popEnterTransition = { fadeIn(animationSpec = tween(durationMillis = 120, delayMillis = 40)) },
            popExitTransition = { fadeOut(animationSpec = tween(durationMillis = 80)) },
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = hasSecondaryOverlay },
        ) {
            composable<SecondaryIdleRoute> {
                // Intentionally empty; retained top-level tab shows directly beneath.
            }
            composable<NexTVRoute.Epg> {
                RouteInsetContainer(route = NexTVRoute.Epg) {
                    EpgScreen(
                        contentFocusRequester = epgContentFocusRequester,
                        railFocusRequester = railFocusRequesters.getValue(NexTVRoute.LiveTv),
                        onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                        onNavigateBack = onNavigateBackFromEpgGrid,
                        onLaunchPlayback = onLaunchPlayback,
                    )
                }
            }
            composable<NexTVRoute.VodDetail> {
                RouteInsetContainer(route = NexTVRoute.VodDetail(tmdbId = 0L, mediaType = "movie")) {
                    VodDetailScreen(
                        contentFocusRequester = detailContentFocusRequester,
                        railFocusRequester = railFocusRequesters.getValue(activeTopLevelRoute),
                        onNavigateBack = onNavigateBack,
                        onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                        onOpenVodDetail = onOpenVodDetail,
                        onLaunchPlayback = onLaunchPlayback,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopLevelTabContent(
    route: NexTVRoute,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onNavigateToRoute: (NexTVRoute) -> Unit,
    onOpenEpgGrid: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenVodDetailWithPicker: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenStremioVodDetail: (stremioId: String, mediaType: String, addonId: String?) -> Unit,
    onOpenStremioVodDetailWithPicker: (stremioId: String, mediaType: String, addonId: String?) -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
) {
    when (route) {
        NexTVRoute.Home -> RouteInsetContainer(route = NexTVRoute.Home) {
            HomeScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = railFocusRequester,
                onNavigateToRoute = onNavigateToRoute,
                onOpenVodDetail = onOpenVodDetail,
                onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        NexTVRoute.LiveTv -> RouteInsetContainer(route = NexTVRoute.LiveTv) {
            LiveTvScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = railFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onOpenEpgGrid = onOpenEpgGrid,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        NexTVRoute.VodMovies -> RouteInsetContainer(route = NexTVRoute.VodMovies) {
            MoviesScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = railFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onOpenVodDetail = onOpenVodDetail,
                onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
                onOpenStremioVodDetail = onOpenStremioVodDetail,
                onOpenStremioVodDetailWithPicker = onOpenStremioVodDetailWithPicker,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        NexTVRoute.VodSeries -> RouteInsetContainer(route = NexTVRoute.VodSeries) {
            SeriesScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = railFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onOpenVodDetail = onOpenVodDetail,
                onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
                onOpenStremioVodDetail = onOpenStremioVodDetail,
                onOpenStremioVodDetailWithPicker = onOpenStremioVodDetailWithPicker,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        NexTVRoute.SearchTorrents -> RouteInsetContainer(route = NexTVRoute.SearchTorrents) {
            SearchTorrentsScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = railFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onOpenVodDetail = onOpenVodDetail,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        NexTVRoute.Favorites -> RouteInsetContainer(route = NexTVRoute.Favorites) {
            FavoritesScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = railFocusRequester,
                onOpenLiveTv = { onNavigateToRoute(NexTVRoute.LiveTv) },
                onOpenMovies = { onNavigateToRoute(NexTVRoute.VodMovies) },
                onOpenVodDetail = onOpenVodDetail,
                onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        NexTVRoute.Settings -> RouteInsetContainer(route = NexTVRoute.Settings) {
            SettingsScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = railFocusRequester,
            )
        }
        NexTVRoute.Epg,
        is NexTVRoute.VodDetail,
        -> Unit
    }
}
