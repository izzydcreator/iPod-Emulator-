package com.example.player.data

import android.content.Context
import com.example.player.model.PlayerState
import com.example.player.model.RepeatMode
import com.example.player.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PersistedPlaybackSnapshot(
    val queueTrackIds: List<String> = emptyList(),
    val originalQueueTrackIds: List<String> = emptyList(),
    val currentTrackId: String? = null,
    val positionMs: Int = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val wheelClicksEnabled: Boolean = false,
    val wheelHapticsEnabled: Boolean = true,
)

/**
 * Pure JSON codec and reconciler for `playback_state.json`.
 */
object PlaybackSnapshotCodec {
    fun encode(snapshot: PersistedPlaybackSnapshot): String {
        val root = JSONObject()
        val queueJson = JSONArray()
        snapshot.queueTrackIds.forEach { queueJson.put(it) }
        val origJson = JSONArray()
        snapshot.originalQueueTrackIds.forEach { origJson.put(it) }

        root.put("queueTrackIds", queueJson)
        root.put("originalQueueTrackIds", origJson)
        if (snapshot.currentTrackId != null) root.put("currentTrackId", snapshot.currentTrackId)
        else root.put("currentTrackId", JSONObject.NULL)
        root.put("positionMs", snapshot.positionMs.coerceAtLeast(0))
        root.put("shuffle", snapshot.shuffle)
        root.put("repeat", snapshot.repeat.name)
        root.put("wheelClicksEnabled", snapshot.wheelClicksEnabled)
        root.put("wheelHapticsEnabled", snapshot.wheelHapticsEnabled)
        return root.toString(2)
    }

    fun decode(rawJson: String): PersistedPlaybackSnapshot? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val root = JSONObject(rawJson)
            val queueIds = mutableListOf<String>()
            val queueJson = root.optJSONArray("queueTrackIds") ?: JSONArray()
            for (i in 0 until queueJson.length()) {
                queueJson.optString(i).takeIf { it.isNotBlank() }?.let(queueIds::add)
            }

            val origIds = mutableListOf<String>()
            val origJson = root.optJSONArray("originalQueueTrackIds") ?: JSONArray()
            for (i in 0 until origJson.length()) {
                origJson.optString(i).takeIf { it.isNotBlank() }?.let(origIds::add)
            }

            val currentId = root.optString("currentTrackId").takeIf { it.isNotBlank() && it != "null" }
            val repeatName = root.optString("repeat", RepeatMode.OFF.name)
            val repeat = RepeatMode.entries.firstOrNull { it.name == repeatName } ?: RepeatMode.OFF

            PersistedPlaybackSnapshot(
                queueTrackIds = queueIds,
                originalQueueTrackIds = origIds,
                currentTrackId = currentId,
                positionMs = root.optInt("positionMs", 0).coerceAtLeast(0),
                shuffle = root.optBoolean("shuffle", false),
                repeat = repeat,
                wheelClicksEnabled = root.optBoolean("wheelClicksEnabled", false),
                wheelHapticsEnabled = root.optBoolean("wheelHapticsEnabled", true),
            )
        }.getOrNull()
    }

    fun fromPlayerState(
        state: PlayerState,
        wheelClicksEnabled: Boolean = false,
        wheelHapticsEnabled: Boolean = true,
    ): PersistedPlaybackSnapshot =
        PersistedPlaybackSnapshot(
            queueTrackIds = state.queue.map { it.id },
            originalQueueTrackIds = state.originalQueue.map { it.id },
            currentTrackId = state.currentTrack?.id,
            positionMs = state.positionMs.coerceAtLeast(0),
            shuffle = state.shuffle,
            repeat = state.repeat,
            wheelClicksEnabled = wheelClicksEnabled,
            wheelHapticsEnabled = wheelHapticsEnabled,
        )

    fun reconcile(
        snapshot: PersistedPlaybackSnapshot,
        availableTracks: List<Track>,
    ): PlayerState {
        if (availableTracks.isEmpty()) {
            return PlayerState(shuffle = snapshot.shuffle, repeat = snapshot.repeat)
        }
        val byId = availableTracks.associateBy { it.id }
        val queue = snapshot.queueTrackIds.mapNotNull { byId[it] }
        if (queue.isEmpty()) {
            return PlayerState(shuffle = snapshot.shuffle, repeat = snapshot.repeat)
        }

        val origQueue = snapshot.originalQueueTrackIds.mapNotNull { byId[it] }.ifEmpty { queue }
        val savedIdx = snapshot.currentTrackId?.let { id ->
            queue.indexOfFirst { it.id == id }
        } ?: 0
        val safeIdx = if (savedIdx >= 0) savedIdx else 0
        val track = queue[safeIdx]
        val maxMs = if (track.durationSec > 0) track.durationSec * 1000 else Int.MAX_VALUE
        val safePos = snapshot.positionMs.coerceIn(0, maxMs)

        return PlayerState(
            queue = queue,
            originalQueue = origQueue,
            index = safeIdx,
            isPlaying = false,
            positionMs = safePos,
            durationMs = if (track.durationSec > 0) track.durationSec * 1000 else 0,
            shuffle = snapshot.shuffle,
            repeat = snapshot.repeat,
        )
    }
}

interface PlaybackStateStore {
    suspend fun load(): PersistedPlaybackSnapshot?
    suspend fun save(snapshot: PersistedPlaybackSnapshot)
}

class LocalPlaybackStateStore(context: Context) : PlaybackStateStore {
    private val stateFile = File(context.filesDir, "playback_state.json")
    private val tmpFile = File(context.filesDir, "playback_state.json.tmp")

    override suspend fun load(): PersistedPlaybackSnapshot? = withContext(Dispatchers.IO) {
        if (!stateFile.exists()) return@withContext null
        val raw = runCatching { stateFile.readText() }.getOrDefault("")
        PlaybackSnapshotCodec.decode(raw)
    }

    override suspend fun save(snapshot: PersistedPlaybackSnapshot) {
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = PlaybackSnapshotCodec.encode(snapshot)
                tmpFile.writeText(encoded)
                if (!tmpFile.renameTo(stateFile)) {
                    stateFile.writeText(encoded)
                    tmpFile.delete()
                }
            }
        }
    }
}
