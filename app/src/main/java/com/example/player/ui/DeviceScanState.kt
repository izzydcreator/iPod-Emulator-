package com.example.player.ui

import androidx.compose.runtime.Immutable

@Immutable
sealed interface ScanPhase {
    data object Idle : ScanPhase
    data object RequestingPermission : ScanPhase
    data class Scanning(val foundCount: Int) : ScanPhase
    data class Saving(val foundCount: Int) : ScanPhase
    data class Complete(
        val addedCount: Int,
        val skippedCount: Int,
        val removedCount: Int,
        val totalFound: Int,
    ) : ScanPhase {
        val summaryText: String
            get() {
                val addedLabel = if (addedCount == 1) "song" else "songs"
                val skippedLabel = if (skippedCount == 1) "duplicate" else "duplicates"
                val base = "Added $addedCount $addedLabel, skipped $skippedCount $skippedLabel"
                return if (removedCount > 0) "$base ($removedCount missing removed)" else base
            }
    }
    data class PermissionDenied(val showSettingsHint: Boolean = true) : ScanPhase
    data class Error(val message: String) : ScanPhase
}
