package com.nextv.feature.settings

/**
 * Calm, two-level Settings top-level categories.
 * Keeps pure Kotlin metadata separate from Compose icons so it is directly unit-testable.
 */
enum class SettingsCategory(
    val label: String,
    val defaultHelper: String,
) {
    SETUP_ACCOUNTS(
        label = "Setup & Accounts",
        defaultHelper = "Connect playlists, TMDB, Real-Debrid, add-ons, or pair from your phone.",
    ),
    LIVE_TV_GUIDE(
        label = "Live TV & Guide",
        defaultHelper = "Sync your TV guide, manage Auto-EPG, hidden channels, and pinned categories.",
    ),
    PLAYBACK(
        label = "Playback",
        defaultHelper = "Choose default playback behavior, skip intro, auto-next, and subtitle size.",
    ),
    APPEARANCE(
        label = "Appearance",
        defaultHelper = "Customize Movies & TV Series browse rows, aspect ratio, and subtitle look.",
    ),
    BACKUP_UPDATES(
        label = "Backup & Updates",
        defaultHelper = "Check for Vigil updates, back up your setup, or open diagnostics.",
    ),
}
