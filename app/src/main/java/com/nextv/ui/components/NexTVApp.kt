package com.nextv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun NexTVApp(
    viewModel: ShellViewModel = hiltViewModel(),
) {
    val status by viewModel.systemStatus.collectAsStateWithLifecycle()
    val livePiPState by viewModel.livePiPState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val showUpdatePrompt by viewModel.showUpdatePrompt.collectAsStateWithLifecycle()
    NexTVShell(
        status = status,
        livePiPState = livePiPState,
        onStopLivePiP = viewModel::stopLivePiP,
        onVodPlaybackStarting = viewModel::onVodPlaybackStarting,
        onLiveFullscreenStarting = viewModel::onLiveFullscreenStarting,
        updateState = updateState,
        showUpdatePrompt = showUpdatePrompt,
        currentVersionName = viewModel.currentVersionName,
        onStartUpdateDownload = viewModel::onStartUpdateDownload,
        onCancelUpdateDownload = viewModel::onCancelUpdateDownload,
        onDismissUpdatePrompt = viewModel::onDismissUpdatePrompt,
        onRefreshInstallPermission = viewModel::onRefreshInstallPermission,
    )
}
