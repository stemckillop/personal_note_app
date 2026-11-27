package com.squishy.mynotesapp.data.media

import android.media.MediaDataSource
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class PlaybackState(
    val noteId: Long? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
)

/** Plays one voice memo at a time and publishes progress for the UI. */
@Singleton
class AudioPlayer @Inject constructor(
    private val media: MediaStorage,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null
    private var progressJob: Job? = null
    private var loadJob: Job? = null

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    fun toggle(noteId: Long, path: String, encrypted: Boolean) {
        val current = _state.value
        val p = player
        when {
            current.noteId == noteId && p != null && p.isPlaying -> {
                p.pause()
                progressJob?.cancel()
                _state.value = current.copy(isPlaying = false)
            }
            current.noteId == noteId && p != null -> {
                p.start()
                _state.value = current.copy(isPlaying = true)
                trackProgress()
            }
            else -> play(noteId, path, encrypted)
        }
    }

    private fun play(noteId: Long, path: String, encrypted: Boolean) {
        stop()
        loadJob = scope.launch {
            val p = runCatching {
                MediaPlayer().apply {
                    if (encrypted) {
                        // Decrypt into memory and stream from there; plaintext audio never hits disk.
                        setDataSource(ByteArrayDataSource(media.readDecrypted(path)))
                    } else {
                        setDataSource(path)
                    }
                    prepare()
                    setOnCompletionListener { stop() }
                    start()
                }
            }.getOrNull() ?: return@launch
            player = p
            _state.value = PlaybackState(noteId, true, 0, p.duration.toLong())
            trackProgress()
        }
    }

    private fun trackProgress() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val p = player ?: break
                _state.value = _state.value.copy(positionMs = p.currentPosition.toLong())
                delay(200)
            }
        }
    }

    fun stop() {
        loadJob?.cancel()
        progressJob?.cancel()
        player?.release()
        player = null
        _state.value = PlaybackState()
    }

    /** Stops playback if it belongs to the given note (e.g. the note is being deleted). */
    fun stopIfPlaying(noteId: Long) {
        if (_state.value.noteId == noteId) stop()
    }
}

private class ByteArrayDataSource(private val bytes: ByteArray) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= bytes.size) return -1
        val count = minOf(size.toLong(), bytes.size - position).toInt()
        System.arraycopy(bytes, position.toInt(), buffer, offset, count)
        return count
    }

    override fun getSize(): Long = bytes.size.toLong()

    override fun close() = Unit
}
