package com.example.player.provider

import androidx.compose.runtime.Immutable

/**
 * Masked status of the resolved Jamendo Client ID so dev/debug error states can
 * confirm injection without ever exposing the full identifier.
 */
@Immutable
data class ClientIdResolution(
    val value: String?,
    val source: String,
    val maskedPreview: String,
    val missingReason: String? = null,
) {
    val isConfigured: Boolean
        get() = !value.isNullOrBlank()

    val diagnosticLine: String
        get() = if (isConfigured) {
            "Key: set ($maskedPreview) via $source"
        } else {
            "Key: missing (${missingReason ?: "empty"})"
        }
}

/**
 * Pure JVM resolver for the built-in Jamendo Client ID:
 * 1. BuildConfig.JAMENDO_CLIENT_ID (Secrets Gradle Plugin / .env / CI secret)
 * 2. Optional string resource fallback (blank by default in source)
 */
object JamendoClientIdResolver {
    const val PLACEHOLDER_CLIENT_ID = "YOUR_JAMENDO_CLIENT_ID"

    fun resolve(
        buildConfigValue: String?,
        resourceFallbackValue: String? = null,
    ): ClientIdResolution {
        val candidates = listOf(
            "BuildConfig" to buildConfigValue,
            "Resource Config" to resourceFallbackValue,
        )

        var sawPlaceholder = false
        for ((source, raw) in candidates) {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) continue
            if (trimmed.equals(PLACEHOLDER_CLIENT_ID, ignoreCase = true)) {
                sawPlaceholder = true
                continue
            }
            return ClientIdResolution(
                value = trimmed,
                source = source,
                maskedPreview = mask(trimmed),
            )
        }

        return ClientIdResolution(
            value = null,
            source = "None",
            maskedPreview = "none",
            missingReason = if (sawPlaceholder) "placeholder" else "empty",
        )
    }

    fun mask(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "none"
        return if (trimmed.length <= 4) {
            "••••"
        } else {
            "${trimmed.take(4)}••••"
        }
    }
}
