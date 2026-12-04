package com.aicattalk.core.audio.record

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import androidx.core.content.ContextCompat
import com.aicattalk.core.audio.dsp.AudioFilters
import com.aicattalk.domain.audio.AudioRecorder
import com.aicattalk.domain.audio.RecordingEvent
import com.aicattalk.domain.audio.RecordingFailure
import com.aicattalk.domain.audio.RecordingAbortedException
import com.aicattalk.domain.audio.RecordingResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real microphone capture using [AudioRecord] (PCM 16-bit mono @ 44.1 kHz with
 * 16 kHz fallback). Includes:
 *  - DC removal and a gentle noise gate (post-capture, so the raw capture is honest)
 *  - frame-level RMS metering for the live waveform
 *  - energy-based voice-activity detection with configurable silence tail
 *  - automatic stop on silence, maximum duration, or explicit [stop]
 *
 * The recorder never runs without RECORD_AUDIO having been granted; the UI is
 * required to show a visible recording indicator while it runs.
 */
@Singleton
class AudioRecorderImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : AudioRecorder {

    private val mutex = Mutex()
    @Volatile private var activeRecord: AudioRecord? = null
    @Volatile private var stopRequested = false
    @Volatile private var isRecording = false

    private var noiseSuppressor: NoiseSuppressor? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var autoGain: AutomaticGainControl? = null

    override fun isRecording(): Boolean = isRecording

    @SuppressLint("MissingPermission")
    override suspend fun record(
        maxDurationMs: Long,
        silenceDetection: Boolean,
        silenceThresholdDb: Float,
        silenceTailMs: Int,
        onEvent: (RecordingEvent) -> Unit
    ): RecordingResult = mutex.withLock {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            val failed = RecordingEvent.Failed(RecordingFailure.PERMISSION_DENIED)
            onEvent(failed)
            throw SecurityException("RECORD_AUDIO not granted")
        }

        val (record, sampleRate) = createRecord()
            ?: run {
                onEvent(RecordingEvent.Failed(RecordingFailure.INITIALIZATION_FAILED))
                throw IllegalStateException("Could not initialise AudioRecord")
            }

        activeRecord = record
        stopRequested = false
        val buffer = ByteArrayOutputStream(44100 * 2 * 20)
        val chunk = ShortArray(CHUNK_SAMPLES)
        var elapsedMs = 0L
        var speechStarted = false
        var silentRunMs = 0L
        var hadSpeech = false
        var autoStopped = false

        try {
            enableEffects(record.audioSessionId)
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                onEvent(RecordingEvent.Failed(RecordingFailure.INITIALIZATION_FAILED))
                throw IllegalStateException("AudioRecord failed to start")
            }
            isRecording = true
            onEvent(RecordingEvent.Started(sampleRate))

            withContext(Dispatchers.IO) {
                while (!stopRequested && elapsedMs < maxDurationMs) {
                    val read = record.read(chunk, 0, chunk.size)
                    if (read <= 0) {
                        if (read == AudioRecord.ERROR_DEAD_OBJECT || read == AudioRecord.ERROR_INVALID_OPERATION) {
                            onEvent(RecordingEvent.Failed(RecordingFailure.INTERRUPTED))
                            throw IllegalStateException("AudioRecord error $read")
                        }
                        continue
                    }
                    val frame = chunk.copyOf(read)
                    for (s in frame) {
                        buffer.write(s.toInt() and 0xFF)
                        buffer.write((s.toInt() shr 8) and 0xFF)
                    }

                    val frameMs = read.toLong() * 1000L / sampleRate
                    elapsedMs += frameMs
                    val db = AudioFilters.rmsDb(frame)
                    val aboveThreshold = db > silenceThresholdDb
                    if (aboveThreshold) {
                        hadSpeech = true
                        speechStarted = true
                        silentRunMs = 0
                    } else if (speechStarted) {
                        silentRunMs += frameMs
                    }

                    onEvent(RecordingEvent.Progress(elapsedMs, db, speechStarted && aboveThreshold))

                    if (silenceDetection && speechStarted && silentRunMs >= silenceTailMs) {
                        autoStopped = true
                        break
                    }
                    // Abort early if the first ~2.5s contains no signal at all.
                    if (!hadSpeech && elapsedMs > 2500 && db < silenceThresholdDb - 18f) {
                        onEvent(RecordingEvent.Failed(RecordingFailure.EMPTY_AUDIO))
                        throw RecordingAbortedException(RecordingFailure.EMPTY_AUDIO)
                    }
                }
            }
        } catch (e: RecordingAbortedException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            onEvent(RecordingEvent.Failed(RecordingFailure.PERMISSION_DENIED))
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Recording failed: ${e.javaClass.simpleName}")
            onEvent(RecordingEvent.Failed(RecordingFailure.INTERRUPTED))
            throw e
        } finally {
            runCatching { if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop() }
            record.release()
            releaseEffects()
            activeRecord = null
            isRecording = false
        }

        if (autoStopped) onEvent(RecordingEvent.AutoStoppedBySilence)
        val result = buildResult(buffer, sampleRate)
        onEvent(RecordingEvent.Finished(result))
        result
    }

    private fun buildResult(buffer: ByteArrayOutputStream, sampleRate: Int): RecordingResult {
        val bytes = buffer.toByteArray()
        val count = bytes.size / 2
        val samples = ShortArray(count)
        for (i in 0 until count) {
            val lo = bytes[2 * i].toInt() and 0xFF
            val hi = bytes[2 * i + 1].toInt()
            samples[i] = ((hi shl 8) or lo).toShort()
        }
        val cleaned = AudioFilters.trimSilence(AudioFilters.removeDcOffset(samples), sampleRate)
        return RecordingResult(
            samples = cleaned,
            sampleRate = sampleRate,
            durationMs = cleaned.size.toLong() * 1000L / sampleRate
        )
    }

    override fun stop() {
        stopRequested = true
        runCatching { activeRecord?.stop() }
    }

    override fun release() {
        stopRequested = true
        runCatching { activeRecord?.release() }
        activeRecord = null
        releaseEffects()
    }

    private fun createRecord(): Pair<AudioRecord, Int>? {
        // Prefer UNPROCESSED so our own DSP sees the raw signal, but fall back to
        // MIC — some OEMs reject UNPROCESSED. Then fall back on sample rate.
        val sources = intArrayOf(MediaRecorder.AudioSource.UNPROCESSED, MediaRecorder.AudioSource.MIC)
        val rates = intArrayOf(44100, 16000)
        for (source in sources) {
            for (rate in rates) {
                val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (minBuf <= 0) continue
                val record = runCatching {
                    AudioRecord(
                        source,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 4
                    )
                }.getOrNull() ?: continue
                if (record.state == AudioRecord.STATE_INITIALIZED) return record to rate
                record.release()
            }
        }
        return null
    }

    private fun enableEffects(sessionId: Int) {
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(sessionId)?.also { runCatching { it.enabled = true } }
        }
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = AcousticEchoCanceler.create(sessionId)?.also { runCatching { it.enabled = true } }
        }
        if (AutomaticGainControl.isAvailable()) {
            autoGain = AutomaticGainControl.create(sessionId)?.also { runCatching { it.enabled = true } }
        }
    }

    private fun releaseEffects() {
        runCatching { noiseSuppressor?.release() }
        runCatching { echoCanceler?.release() }
        runCatching { autoGain?.release() }
        noiseSuppressor = null; echoCanceler = null; autoGain = null
    }

    companion object {
        private const val TAG = "AudioRecorder"
        private const val CHUNK_SAMPLES = 1024
    }
}
