package com.example.player.provider

import androidx.compose.runtime.Immutable
import com.example.player.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DownloadItemStatus {
    data object Queued : DownloadItemStatus
    data class Downloading(val progress: Float) : DownloadItemStatus
    data class Completed(val localTrack: Track) : DownloadItemStatus
    data class Failed(val errorMessage: String) : DownloadItemStatus
}

@Immutable
data class DownloadTask(
    val remoteTrack: RemoteTrack,
    val status: DownloadItemStatus,
    val playWhenReady: Boolean = false,
)

@Immutable
data class DownloadQueueState(
    val tasks: Map<String, DownloadTask> = emptyMap(),
    val pendingOrder: List<String> = emptyList(),
    val activeTrackId: String? = null,
) {
    val activeCount: Int
        get() = tasks.values.count {
            it.status is DownloadItemStatus.Queued || it.status is DownloadItemStatus.Downloading
        }

    val activeTask: DownloadTask?
        get() = activeTrackId?.let { tasks[it] }

    fun statusOf(remoteTrackId: String): DownloadItemStatus? = tasks[remoteTrackId]?.status
}

/**
 * Sequential download queue that fetches tracks one at a time via a [MusicProvider].
 * Failed downloads are recorded per track and never block subsequent queued items.
 */
class DownloadQueueManager(
    private val scope: CoroutineScope,
    private val providerLookup: (providerId: String) -> MusicProvider?,
    private val onTrackDownloaded: suspend (remote: RemoteTrack, local: Track, playWhenReady: Boolean) -> Unit,
) {
    private val _state = MutableStateFlow(DownloadQueueState())
    val state: StateFlow<DownloadQueueState> = _state.asStateFlow()

    private var workerJob: Job? = null

    fun enqueue(track: RemoteTrack, playWhenReady: Boolean = false) {
        val existing = _state.value.tasks[track.id]
        if (existing?.status is DownloadItemStatus.Queued ||
            existing?.status is DownloadItemStatus.Downloading
        ) {
            return
        }

        _state.update { current ->
            val updatedTasks = current.tasks + (
                track.id to DownloadTask(
                    remoteTrack = track,
                    status = DownloadItemStatus.Queued,
                    playWhenReady = playWhenReady,
                )
            )
            val updatedOrder = if (track.id in current.pendingOrder) {
                current.pendingOrder
            } else {
                current.pendingOrder + track.id
            }
            current.copy(tasks = updatedTasks, pendingOrder = updatedOrder)
        }
        startWorkerIfIdle()
    }

    fun retry(remoteTrackId: String, playWhenReady: Boolean = false) {
        val task = _state.value.tasks[remoteTrackId] ?: return
        if (task.status !is DownloadItemStatus.Failed) return
        enqueue(task.remoteTrack, playWhenReady = playWhenReady || task.playWhenReady)
    }

    private fun startWorkerIfIdle() {
        if (workerJob?.isActive == true) return
        workerJob = scope.launch {
            while (true) {
                val nextId = _state.value.pendingOrder.firstOrNull() ?: break
                val task = _state.value.tasks[nextId]
                if (task == null) {
                    removeFromPending(nextId)
                    continue
                }

                _state.update { current ->
                    current.copy(
                        activeTrackId = nextId,
                        pendingOrder = current.pendingOrder.drop(1),
                        tasks = current.tasks + (
                            nextId to task.copy(status = DownloadItemStatus.Downloading(0f))
                        ),
                    )
                }

                val provider = providerLookup(task.remoteTrack.providerId)
                if (provider == null) {
                    markFailed(nextId, task, "Provider unavailable")
                    continue
                }

                val result = provider.download(task.remoteTrack) { progress ->
                    val clamped = progress.coerceIn(0f, 1f)
                    _state.update { current ->
                        val latest = current.tasks[nextId] ?: return@update current
                        current.copy(
                            tasks = current.tasks + (
                                nextId to latest.copy(status = DownloadItemStatus.Downloading(clamped))
                            ),
                        )
                    }
                }

                result.fold(
                    onSuccess = { localTrack ->
                        _state.update { current ->
                            current.copy(
                                activeTrackId = null,
                                tasks = current.tasks + (
                                    nextId to task.copy(status = DownloadItemStatus.Completed(localTrack))
                                ),
                            )
                        }
                        onTrackDownloaded(task.remoteTrack, localTrack, task.playWhenReady)
                    },
                    onFailure = { error ->
                        markFailed(nextId, task, error.message ?: "Download failed")
                    },
                )
            }
            _state.update { it.copy(activeTrackId = null) }
        }
    }

    private fun markFailed(id: String, task: DownloadTask, message: String) {
        _state.update { current ->
            current.copy(
                activeTrackId = null,
                tasks = current.tasks + (
                    id to task.copy(status = DownloadItemStatus.Failed(message))
                ),
            )
        }
    }

    private fun removeFromPending(id: String) {
        _state.update { current ->
            current.copy(pendingOrder = current.pendingOrder.filterNot { it == id })
        }
    }
}
