package com.squishy.mynotesapp.data.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class Recording(val file: File, val durationMs: Long)

@Singleton
class AudioRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var recorder: MediaRecorder? = null
    private var output: File? = null
    private var startedAt = 0L

    val isRecording get() = recorder != null

    fun start(file: File) {
        stopAndDiscard()
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION") MediaRecorder()
        }
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioEncodingBitRate(128_000)
        r.setAudioSamplingRate(44_100)
        r.setOutputFile(file.absolutePath)
        r.prepare()
        r.start()
        recorder = r
        output = file
        startedAt = SystemClock.elapsedRealtime()
    }

    /** Stops recording and returns the finished file, or null if nothing usable was captured. */
    fun stop(): Recording? {
        val r = recorder ?: return null
        val file = output
        val duration = SystemClock.elapsedRealtime() - startedAt
        val ok = runCatching { r.stop() }.isSuccess // throws if stopped too quickly
        r.release()
        recorder = null
        output = null
        if (!ok || file == null) {
            file?.delete()
            return null
        }
        return Recording(file, fileDuration(file) ?: duration)
    }

    fun stopAndDiscard() {
        stop()?.file?.delete()
    }

    /** Reads the real length from the file; wall-clock time can drift from what was actually captured. */
    private fun fileDuration(file: File): Long? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally {
            retriever.release()
        }
    }.getOrNull()
}
