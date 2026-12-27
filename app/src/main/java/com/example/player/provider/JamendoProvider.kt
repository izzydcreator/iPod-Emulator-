package com.example.player.provider

import com.example.BuildConfig
import com.example.player.data.LibraryStore
import com.example.player.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Pure JSON parser for Jamendo API v3.0 responses so mapping rules can be unit tested
 * independently of networking.
 */
object JamendoJsonParser {
    const val PROVIDER_ID = "jamendo"

    fun parseTracksResponse(rawJson: String): Result<List<RemoteTrack>> = runCatching {
        if (rawJson.isBlank()) {
            throw IOException("Empty response from Jamendo")
        }
        val root = JSONObject(rawJson)
        val headers = root.optJSONObject("headers")
        if (headers != null && headers.optString("status").equals("failed", ignoreCase = true)) {
            val code = headers.optInt("code", -1)
            val message = headers.optString("error_message").ifBlank { "Jamendo API error" }
            throw IOException("Jamendo error ($code): $message")
        }

        val results = root.optJSONArray("results") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (id.isEmpty()) continue

                val downloadAllowed = obj.optBoolean("audiodownload_allowed", true)
                val downloadUrl = obj.optString("audiodownload").trim()
                val streamUrl = obj.optString("audio").trim()
                val resolvedUrl = when {
                    downloadAllowed && downloadUrl.startsWith("https://") -> downloadUrl
                    streamUrl.startsWith("https://") -> streamUrl
                    downloadAllowed && downloadUrl.startsWith("http://") -> downloadUrl.replaceFirst("http://", "https://")
                    streamUrl.startsWith("http://") -> streamUrl.replaceFirst("http://", "https://")
                    else -> ""
                }
                if (resolvedUrl.isEmpty()) continue

                val artwork = obj.optString("image").trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { if (it.startsWith("http://")) it.replaceFirst("http://", "https://") else it }
                    ?: obj.optString("album_image").trim()
                        .takeIf { it.isNotEmpty() }
                        ?.let { if (it.startsWith("http://")) it.replaceFirst("http://", "https://") else it }

                add(
                    RemoteTrack(
                        id = "jam-$id",
                        providerId = PROVIDER_ID,
                        title = obj.optString("name").trim().ifBlank { "Untitled" },
                        artist = obj.optString("artist_name").trim().ifBlank { "Unknown Artist" },
                        album = obj.optString("album_name").trim().ifBlank { "Jamendo" },
                        durationSec = obj.optInt("duration", 0).coerceAtLeast(0),
                        audioUrl = resolvedUrl,
                        artworkUrl = artwork,
                    ),
                )
            }
        }
    }

    fun buildPlaylist(
        id: String,
        name: String,
        description: String,
        tracks: List<RemoteTrack>,
    ): RemotePlaylist = RemotePlaylist(
        id = id,
        providerId = PROVIDER_ID,
        name = name,
        description = description,
        tracks = tracks,
    )
}

/**
 * [MusicProvider] implementation backed by Jamendo API v3.0 (https://developer.jamendo.com/v3.0).
 * Requires `JAMENDO_CLIENT_ID` configured via AI Studio Secrets / `.env` and injected through BuildConfig.
 */
class JamendoProvider(
    private val libraryStore: LibraryStore,
    private val cacheDir: File,
    private val clientIdProvider: () -> String = { BuildConfig.JAMENDO_CLIENT_ID },
    private val clientIdResolutionProvider: () -> ClientIdResolution = {
        JamendoClientIdResolver.resolve(
            buildConfigValue = clientIdProvider(),
            resourceFallbackValue = null,
        )
    },
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val baseUrl: String = DEFAULT_BASE_URL,
) : MusicProvider {

    override val id: String = JamendoJsonParser.PROVIDER_ID
    override val name: String = "Jamendo"

    fun resolveClientIdStatus(): ClientIdResolution = clientIdResolutionProvider()

    private fun requireClientId(): Result<String> {
        val status = resolveClientIdStatus()
        val clientId = status.value
        return if (clientId.isNullOrBlank()) {
            Result.failure(
                IllegalStateException(
                    "Jamendo Client ID not configured (${status.diagnosticLine}).",
                ),
            )
        } else {
            Result.success(clientId)
        }
    }

    override suspend fun search(query: String, page: Int): Result<List<RemoteTrack>> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

            val clientId = requireClientId().getOrElse { return@withContext Result.failure(it) }
            val encodedQuery = URLEncoder.encode(trimmed, Charsets.UTF_8.name())
            val safePage = page.coerceAtLeast(0)
            val offset = safePage * PAGE_SIZE
            val url = "$baseUrl/tracks/?client_id=$clientId&format=json&include=musicinfo&limit=$PAGE_SIZE&offset=$offset&search=$encodedQuery"

            fetchTracks(url)
        }

    override suspend fun browse(): Result<BrowseResult> = withContext(Dispatchers.IO) {
        val clientId = requireClientId().getOrElse { return@withContext Result.failure(it) }
        val playlists = mutableListOf<RemotePlaylist>()
        var lastError: Throwable? = null

        val featuredUrl = buildFeaturedUrl(baseUrl, clientId)
        fetchTracks(featuredUrl)
            .onSuccess { tracks ->
                if (tracks.isNotEmpty()) {
                    playlists.add(
                        JamendoJsonParser.buildPlaylist(
                            id = "jam-pl-featured",
                            name = "Featured",
                            description = "Staff picks on Jamendo",
                            tracks = tracks,
                        ),
                    )
                }
            }
            .onFailure { lastError = it }

        for ((tag, title, desc) in CURATED_TAGS) {
            val url = buildTagUrl(baseUrl, clientId, tag)
            fetchTracks(url)
                .onSuccess { tracks ->
                    if (tracks.isNotEmpty()) {
                        playlists.add(
                            JamendoJsonParser.buildPlaylist(
                                id = "jam-pl-$tag",
                                name = title,
                                description = desc,
                                tracks = tracks,
                            ),
                        )
                    }
                }
                .onFailure { lastError = it }
        }

        val error = lastError
        if (playlists.isEmpty() && error != null) {
            Result.failure(error)
        } else {
            Result.success(BrowseResult(playlists = playlists))
        }
    }

    override suspend fun download(
        track: RemoteTrack,
        onProgress: (Float) -> Unit,
    ): Result<Track> = withContext(Dispatchers.IO) {
        if (!track.audioUrl.startsWith("https://")) {
            return@withContext Result.failure(IOException("Only HTTPS audio URLs are supported"))
        }

        val downloadDir = File(cacheDir, "jamendo_tmp").apply { mkdirs() }
        val tempFile = File(downloadDir, "${track.id}_${System.currentTimeMillis()}.part")

        try {
            onProgress(0.02f)
            val request = Request.Builder()
                .url(track.audioUrl)
                .header("Accept", "audio/*,*/*")
                .build()

            val extension = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Download failed (HTTP ${response.code})")
                }
                val body = response.body ?: throw IOException("Empty audio response")
                val totalBytes = body.contentLength()
                val detectedExt = detectExtension(track.audioUrl, response.header("Content-Type"))

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var bytesRead = 0L
                        var lastReported = 0f
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            bytesRead += read
                            if (totalBytes > 0L) {
                                val fraction = (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0.02f, 0.94f)
                                if (fraction - lastReported >= 0.02f) {
                                    lastReported = fraction
                                    onProgress(fraction)
                                }
                            }
                        }
                    }
                }
                detectedExt
            }

            if (!tempFile.exists() || tempFile.length() == 0L) {
                throw IOException("Downloaded file is empty")
            }

            onProgress(0.95f)
            val artworkBytes = track.artworkUrl
                ?.takeIf { it.startsWith("https://") }
                ?.let(::fetchArtworkBytesBestEffort)

            val localTrack = libraryStore.indexDownloadedFile(
                tempFile = tempFile,
                suggestedId = track.id,
                extension = extension,
                fallbackTitle = track.title,
                fallbackArtist = track.artist,
                fallbackAlbum = track.album,
                fallbackDurationSec = track.durationSec,
                artworkBytes = artworkBytes,
            ) ?: throw IOException("Unable to index downloaded track")

            onProgress(1f)
            Result.success(localTrack)
        } catch (t: Throwable) {
            tempFile.delete()
            Result.failure(t)
        }
    }

    private fun fetchTracks(url: String): Result<List<RemoteTrack>> = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("Jamendo HTTP ${response.code}")
            }
            JamendoJsonParser.parseTracksResponse(bodyStr).getOrThrow()
        }
    }

    private fun fetchArtworkBytesBestEffort(url: String): ByteArray? = runCatching {
        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val bytes = response.body?.bytes() ?: return@use null
            if (bytes.size in 1..MAX_ARTWORK_BYTES) bytes else null
        }
    }.getOrNull()

    private fun detectExtension(url: String, contentType: String?): String {
        val mime = contentType?.substringBefore(';')?.trim()?.lowercase()
        return when (mime) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/aac" -> "m4a"
            "audio/ogg", "application/ogg" -> "ogg"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/wav", "audio/x-wav" -> "wav"
            else -> {
                val lowerUrl = url.lowercase()
                when {
                    ".flac" in lowerUrl -> "flac"
                    ".ogg" in lowerUrl -> "ogg"
                    ".m4a" in lowerUrl -> "m4a"
                    ".wav" in lowerUrl -> "wav"
                    else -> "mp3"
                }
            }
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.jamendo.com/v3.0"
        const val PAGE_SIZE = 25
        private const val BROWSE_LIMIT = 15
        private const val MAX_ARTWORK_BYTES = 2 * 1024 * 1024

        fun buildFeaturedUrl(baseUrl: String, clientId: String): String =
            "$baseUrl/tracks/?client_id=$clientId&format=json&include=musicinfo&limit=$BROWSE_LIMIT&featured=1&groupby=artist_id&boost=popularity_month"

        fun buildTagUrl(baseUrl: String, clientId: String, tag: String): String =
            "$baseUrl/tracks/?client_id=$clientId&format=json&include=musicinfo&limit=$BROWSE_LIMIT&tags=$tag&groupby=artist_id&boost=popularity_month"

        private val CURATED_TAGS = listOf(
            Triple("electronic", "Electronic", "Synths, beats & club cuts"),
            Triple("indie", "Indie Picks", "Independent bands & vocals"),
            Triple("ambient", "Ambient", "Chill & atmospheric sounds"),
        )

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
