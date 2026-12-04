package com.aicattalk.core.audio.playback

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.aicattalk.domain.audio.AudioPlayer
import com.aicattalk.domain.audio.PlaybackRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Playback engine backed by ExoPlayer (Media3).
 *
 * Pitch handling: [PlaybackParameters] changes speed *without* altering pitch
 * by default, which is what keeps quick auditioning natural. When the response
 * planner requests a small pitch factor, we apply it as speed = 1 and pitch =
 * factor, bounded to 0.85–1.12 — beyond that a recorded cat starts to sound
 * synthetic, so the engine refuses and plays at 1.0 instead.
 */
@OptIn(UnstableApi::class)
@Singleton
class AudioPlayerImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : AudioPlayer {

    private val playerScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var player: ExoPlayer? = null
    private var watchdogJob: Job? = null

    private fun ensurePlayer(): ExoPlayer = player ?: ExoPlayer.Builder(context)
        .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
        .build()
        .also { player = it }

    override suspend fun playAsset(assetPath: String, volume: Float, speed: Float, pitchFactor: Float): Boolean =
        playUri("asset:///$assetPath", volume, speed, pitchFactor)

    /** Extra gain applied on top of the per-call volume (used for gainDb compensation). */

    override suspend fun playFile(path: String, volume: Float, speed: Float): Boolean =
        playUri(if (path.startsWith("file://") || path.startsWith("content://")) path else "file://$path", volume, speed, 1f)

    private suspend fun playUri(uri: String, volume: Float, speed: Float, pitchFactor: Float): Boolean =
        withContext(Dispatchers.Main) {
            runCatching {
                val exo = ensurePlayer()
                exo.setMediaItem(MediaItem.fromUri(uri))
                exo.volume = volume.coerceIn(0f, 1f)
                exo.playbackParameters = playbackParametersFor(speed, pitchFactor)
                exo.prepare()

                suspendCancellableCoroutine<Boolean> { cont ->
                    val l = object : androidx.media3.common.Player.Listener {
                        override fun onPlaybackStateChanged(state: Int) {
                            if (state == androidx.media3.common.Player.STATE_ENDED) {
                                exo.removeListener(this)
                                watchdogJob?.cancel()
                                if (cont.isActive) cont.resume(true)
                            }
                        }

                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            exo.removeListener(this)
                            Log.w(TAG, "Playback error: ${error.errorCodeName}")
                            watchdogJob?.cancel()
                            if (cont.isActive) cont.resume(false)
                        }
                    }
                    exo.addListener(l)
                    exo.play()
                    cont.invokeOnCancellation {
                        exo.removeListener(l)
                        runCatching { exo.stop() }
                    }
                    // Safety net: never hang forever on a corrupt or zero-length asset.
                    // Reuse the player's scope: a fresh CoroutineScope per call would
                    // never be cancelled and would pile up unbounded.
                    watchdogJob = playerScope.launch {
                        delay(MAX_CLIP_WAIT_MS)
                        if (cont.isActive) {
                            exo.removeListener(l)
                            cont.resume(false)
                        }
                    }
                }
            }.getOrDefault(false)
        }

    override suspend fun playSequence(requests: List<PlaybackRequest>, volume: Float, speed: Float) {
        for (request in requests) {
            // Gain staging happens here: a response plan may ask for e.g. −3 dB on a
            // purr so multi-part sequences don't jump in loudness.
            val gain = Math.pow(10.0, request.gainDb / 20.0).toFloat()
            val ok = playAsset(
                request.assetPath,
                (volume * gain).coerceIn(0f, 1f),
                speed,
                request.pitchFactor
            )
            if (!ok) Log.w(TAG, "Skipping missing asset ${request.assetPath}")
            delay(request.trailingGapMs)
        }
    }

    private fun playbackParametersFor(speed: Float, pitchFactor: Float): PlaybackParameters {
        val safeSpeed = speed.coerceIn(0.5f, 2f)
        // Only shift pitch when the request stays inside the natural window and
        // speed is neutral — combined shifts get artefacty on small speakers.
        val safePitch = if (kotlin.math.abs(safeSpeed - 1f) < 0.01f) {
            pitchFactor.coerceIn(MIN_PITCH, MAX_PITCH)
        } else 1f
        return PlaybackParameters(safeSpeed, safePitch)
    }

    override fun stop() {
        runCatching { player?.pause() }
        runCatching { player?.stop() }
    }

    override fun release() {
        watchdogJob?.cancel()
        watchdogJob = null
        runCatching { player?.release() }
        player = null
    }

    companion object {
        private const val TAG = "AudioPlayer"
        private const val MIN_PITCH = 0.85f
        private const val MAX_PITCH = 1.12f
        private const val MAX_CLIP_WAIT_MS = 12_000L
    }
}
