package com.aicattalk.core.ai.classifier

import android.content.Context
import android.util.Log
import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.SoundClassification
import com.aicattalk.core.model.WeightedSound
import com.aicattalk.domain.audio.CatSoundClassifier
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs the trained cat-vocalisation model with TensorFlow Lite.
 *
 * Model contract (documented in docs/MODEL_CARD.md and produced by
 * `tools/train_cat_classifier.py`):
 *   input  : float32[1, 101, 64, 1]  log-mel spectrogram, mean/var normalised
 *   output : float32[1, 8]           softmax over CatSoundType.classifierClasses
 *
 * If `assets/models/cat_sound_cnn.tflite` is absent the interpreter is never
 * created and [isTrainedModelAvailable] stays false — the app then relies on
 * [SignalHeuristicClassifier] and never claims a model inference happened.
 */
@Singleton
class TfliteCatSoundClassifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fallback: SignalHeuristicClassifier
) : CatSoundClassifier {

    override val modelVersion: String
        get() = if (isTrainedModelAvailable) "cnn-v1-tflite" else fallback.modelVersion

    @Volatile private var interpreter: Interpreter? = null
    @Volatile private var loadAttempted = false

    override val isTrainedModelAvailable: Boolean
        get() = ensureInterpreter() != null

    private fun ensureInterpreter(): Interpreter? {
        interpreter?.let { return it }
        if (loadAttempted) return interpreter
        synchronized(this) {
            if (loadAttempted) return interpreter
            loadAttempted = true
            interpreter = runCatching {
                val mapped = loadModelFile() ?: return null
                val options = Interpreter.Options().apply {
                    setNumThreads(2)
                    setUseXNNPACK(true)
                }
                Interpreter(mapped, options).also {
                    Log.i(TAG, "Loaded TFLite cat classifier: ${MODEL_ASSET}")
                }
            }.onFailure { Log.w(TAG, "TFLite model unavailable: ${it.javaClass.simpleName}") }
                .getOrNull()
            return interpreter
        }
    }

    private fun loadModelFile(): MappedByteBuffer? {
        val assets = context.assets
        if (MODEL_ASSET !in assets.list("models").orEmpty()) {
            Log.i(TAG, "No bundled model at assets/$MODEL_ASSET — using signal-based fallback")
            return null
        }
        return runCatching {
            assets.openFd(MODEL_ASSET).use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).channel
                    .map(FileChannel.MapMode.READ_ONLY, descriptor.startOffset, descriptor.declaredLength)
            }
        }.getOrElse {
            Log.w(TAG, "Model file load failed: ${it.message}")
            null
        }
    }

    override suspend fun classify(
        features: AcousticFeatures,
        samples: ShortArray,
        sampleRate: Int
    ): SoundClassification = withContext(Dispatchers.Default) {
        val interp = ensureInterpreter()
        if (interp == null || samples.isEmpty()) {
            return@withContext fallback.classify(features, samples, sampleRate)
        }
        runCatching {
            val mel = Spectrogram.compute(samples, sampleRate)
            val input = ByteBuffer.allocateDirect(4 * 1 * mel.size * mel[0].size).order(ByteOrder.nativeOrder())
            for (frame in mel) for (v in frame) input.putFloat(v)
            input.rewind()

            val output = Array(1) { FloatArray(CatSoundType.classifierClasses.size) }
            interp.run(input, output)
            val probs = output[0]
            val ranked = CatSoundType.classifierClasses.indices
                .map { CatSoundType.classifierClasses[it] to probs[it] }
                .sortedByDescending { it.second }
            val top = ranked.first()
            val second = ranked.getOrNull(1)
            SoundClassification(
                soundType = top.first,
                confidence = top.second.coerceIn(0f, 1f),
                alternatives = ranked.drop(1).take(3).map { WeightedSound(it.first, it.second) },
                features = features,
                modelVersion = if (top.second >= 0.5f || second == null) modelVersion
                    else "$modelVersion (uncertain)"
            )
        }.getOrElse {
            Log.w(TAG, "Inference failed, using signal fallback: ${it.javaClass.simpleName}")
            fallback.classify(features, samples, sampleRate)
        }
    }

    override fun release() {
        runCatching { interpreter?.close() }
        interpreter = null
        loadAttempted = false
    }

    companion object {
        private const val TAG = "TfliteClassifier"
        private const val MODEL_ASSET = "models/cat_sound_cnn.tflite"
    }
}
