package com.aicattalk.domain.usecase

import com.aicattalk.core.model.CatIntentPlan
import com.aicattalk.core.model.CatVocalization
import com.aicattalk.core.model.UserSettings
import com.aicattalk.domain.audio.AudioPlayer
import com.aicattalk.domain.audio.PlaybackRequest
import javax.inject.Inject

/**
 * Turns a [CatIntentPlan] into real playback.
 *
 * Guarantees:
 *  · Consecutive responses never use the same clip (rotation with memory).
 *  · Volume/speed respect the user's settings; pitch stays within the natural
 *    window enforced by the player.
 *  · Returns the asset ids actually played so history can record them, and
 *    fails loudly (empty list) when no audio assets are installed.
 */
class SpeakCatResponseUseCase @Inject constructor(
    private val player: AudioPlayer,
    private val catalog: PlaybackCatalog
) {
    private var lastAssetId: String? = null
    private var rotationSeed = 0

    data class PlaybackOutcome(
        val playedAssetIds: List<String>,
        val success: Boolean
    )

    suspend operator fun invoke(plan: CatIntentPlan, settings: UserSettings): PlaybackOutcome {
        val requests = ArrayList<PlaybackRequest>(plan.vocalizations.size)
        val played = ArrayList<String>(plan.vocalizations.size)

        for (vocalization in plan.vocalizations) {
            val asset = catalog.pickRotating(vocalization, lastAssetId, rotationSeed++)
                ?: continue
            lastAssetId = asset.id
            played += asset.id
            requests += PlaybackRequest(
                assetPath = asset.assetPath,
                // A tiny breath between clips keeps sequences from sounding stitched.
                trailingGapMs = 160L + (plan.vocalizations.size - 1) * 60L,
                pitchFactor = plan.pitchFactor,
                gainDb = plan.gainDb
            )
        }

        if (requests.isEmpty()) return PlaybackOutcome(emptyList(), success = false)

        player.playSequence(
            requests = requests,
            volume = settings.soundVolume,
            speed = settings.playbackSpeed
        )
        return PlaybackOutcome(played, success = true)
    }

    /** Plays a single library clip by vocalisation, used by the sound library preview. */
    suspend fun preview(vocalization: CatVocalization, settings: UserSettings): Boolean {
        val asset = catalog.pickRotating(vocalization, lastAssetId, rotationSeed++) ?: return false
        lastAssetId = asset.id
        return player.playAsset(asset.assetPath, settings.soundVolume, settings.playbackSpeed, 1f)
    }

    suspend fun previewAsset(assetPath: String, settings: UserSettings): Boolean =
        player.playAsset(assetPath, settings.soundVolume, settings.playbackSpeed, 1f)

    fun stop() = player.stop()
}

/** Playback-facing view of the sound catalogue (keeps domain free of constants). */
interface PlaybackCatalog {
    fun pickRotating(vocalization: CatVocalization, previousAssetId: String?, seed: Int): PlayedAsset?
}

data class PlayedAsset(val id: String, val assetPath: String)
