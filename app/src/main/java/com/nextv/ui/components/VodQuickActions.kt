package com.nextv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * TV-safe long-press (`DPAD_CENTER` / `Enter` held >= [longPressTimeoutMs] or native `isLongPress`)
 * plus `KEYCODE_MENU` quick-actions trigger. Strictly consumes the matching key-up event so
 * releasing the button after opening the dialog never fires a normal click/navigation.
 */
fun Modifier.tvLongPressAndMenu(
    enabled: Boolean = true,
    longPressTimeoutMs: Long = 500L,
    onTrigger: () -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    composed {
        val currentOnTrigger by rememberUpdatedState(onTrigger)
        val scope = rememberCoroutineScope()
        var isNodeFocused by remember { mutableStateOf(false) }
        var holdJob by remember { mutableStateOf<Job?>(null) }
        var suppressNextConfirmKeyUp by remember { mutableStateOf(false) }
        var menuKeyConsumed by remember { mutableStateOf(false) }

        DisposableEffect(Unit) {
            onDispose {
                holdJob?.cancel()
                holdJob = null
                suppressNextConfirmKeyUp = false
                menuKeyConsumed = false
            }
        }

        this
            .onFocusChanged { state ->
                isNodeFocused = state.hasFocus
                if (!state.hasFocus) {
                    holdJob?.cancel()
                    holdJob = null
                    suppressNextConfirmKeyUp = false
                    menuKeyConsumed = false
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                when (keyEvent.key) {
                    Key.Menu -> {
                        when (keyEvent.type) {
                            KeyEventType.KeyDown -> {
                                if (native.repeatCount == 0 && isNodeFocused) {
                                    holdJob?.cancel()
                                    holdJob = null
                                    menuKeyConsumed = true
                                    currentOnTrigger()
                                }
                                isNodeFocused
                            }
                            KeyEventType.KeyUp -> {
                                if (menuKeyConsumed) {
                                    menuKeyConsumed = false
                                    true
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    }

                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        when (keyEvent.type) {
                            KeyEventType.KeyDown -> {
                                if (suppressNextConfirmKeyUp) {
                                    true
                                } else if (isNodeFocused && native.isLongPress) {
                                    holdJob?.cancel()
                                    holdJob = null
                                    suppressNextConfirmKeyUp = true
                                    currentOnTrigger()
                                    true
                                } else if (isNodeFocused && native.repeatCount > 0 && holdJob != null) {
                                    true
                                } else {
                                    if (isNodeFocused && native.repeatCount == 0 && holdJob == null) {
                                        holdJob = scope.launch {
                                            delay(longPressTimeoutMs)
                                            holdJob = null
                                            if (isNodeFocused) {
                                                suppressNextConfirmKeyUp = true
                                                currentOnTrigger()
                                            }
                                        }
                                    }
                                    false
                                }
                            }
                            KeyEventType.KeyUp -> {
                                holdJob?.cancel()
                                holdJob = null
                                if (suppressNextConfirmKeyUp) {
                                    suppressNextConfirmKeyUp = false
                                    true
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    }

                    else -> false
                }
            }
    }
}

/**
 * Contextual payload passed into [VodQuickActionsSheet] from Home, Movies, Series, and Watchlist cards.
 */
data class VodQuickActionTarget(
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
    val subtitle: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val releaseYear: String? = null,
    val rawRating: Double? = null,
    val stremioId: String? = null,
    val stremioAddonId: String? = null,
    val continueWatchingMediaKey: String? = null,
    val isResume: Boolean = false,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
)

/**
 * Reuses the refined neutral obsidian [ObsidianActionSheetDialog] for universal VOD quick actions.
 */
@Composable
fun VodQuickActionsSheet(
    target: VodQuickActionTarget,
    isWatched: Boolean,
    isInWatchlist: Boolean,
    onPlayBestSource: () -> Unit,
    onChooseSource: () -> Unit,
    onOpenDetails: () -> Unit,
    onToggleWatched: () -> Unit,
    onToggleWatchlist: () -> Unit,
    isEpisodeInWatchlist: Boolean = false,
    onToggleEpisodeWatchlist: (() -> Unit)? = null,
    onRemoveFromContinueWatching: (() -> Unit)? = null,
    playNowLabel: String? = null,
    detailsLabel: String = "Open Details",
    watchlistAddLabel: String? = null,
    seeAllRowLabel: String? = null,
    onSeeAllRow: (() -> Unit)? = null,
    onOpenFilter: (() -> Unit)? = null,
    onOpenSearch: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val isTvEpisodeTarget = target.mediaType == "tv" &&
        target.seasonNumber != null &&
        target.episodeNumber != null
    val options = buildList {
        add(
            ObsidianActionSheetOption(
                label = playNowLabel ?: if (target.isResume) "Resume Best Source" else "Play Best Source",
                onClick = onPlayBestSource,
            ),
        )
        if (target.tmdbId > 0L) {
            add(
                ObsidianActionSheetOption(
                    label = if (isInWatchlist) {
                        if (isTvEpisodeTarget) "Remove Series from Watchlist" else "Remove from Watchlist"
                    } else {
                        watchlistAddLabel ?: if (isTvEpisodeTarget) "Add Series to Watchlist" else "Add to Watchlist"
                    },
                    onClick = onToggleWatchlist,
                ),
            )
        }
        add(
            ObsidianActionSheetOption(
                label = detailsLabel,
                onClick = onOpenDetails,
            ),
        )
        if (!seeAllRowLabel.isNullOrBlank() && onSeeAllRow != null) {
            add(
                ObsidianActionSheetOption(
                    label = seeAllRowLabel,
                    onClick = onSeeAllRow,
                ),
            )
        }
        if (onOpenFilter != null) {
            add(
                ObsidianActionSheetOption(
                    label = "Filter",
                    onClick = onOpenFilter,
                ),
            )
        }
        if (onOpenSearch != null) {
            add(
                ObsidianActionSheetOption(
                    label = "Search",
                    onClick = onOpenSearch,
                ),
            )
        }
        add(
            ObsidianActionSheetOption(
                label = "Choose Source...",
                onClick = onChooseSource,
            ),
        )
        if (target.tmdbId > 0L) {
            add(
                ObsidianActionSheetOption(
                    label = if (isWatched) "Mark Unwatched" else "Mark Watched",
                    onClick = onToggleWatched,
                ),
            )
            if (isTvEpisodeTarget && onToggleEpisodeWatchlist != null) {
                add(
                    ObsidianActionSheetOption(
                        label = if (isEpisodeInWatchlist) {
                            "Remove Episode from Watchlist"
                        } else {
                            "Save This Episode Only"
                        },
                        onClick = onToggleEpisodeWatchlist,
                    ),
                )
            }
        }
        if (target.continueWatchingMediaKey != null && onRemoveFromContinueWatching != null) {
            add(
                ObsidianActionSheetOption(
                    label = "Remove from Continue Watching",
                    isDestructive = true,
                    onClick = onRemoveFromContinueWatching,
                ),
            )
        }
    }

    ObsidianActionSheetDialog(
        title = target.title,
        subtitle = target.subtitle,
        options = options,
        onDismiss = onDismiss,
    )
}
