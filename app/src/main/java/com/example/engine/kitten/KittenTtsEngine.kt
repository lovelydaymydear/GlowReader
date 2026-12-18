package com.example.engine.kitten

import android.content.Context
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.roundToInt

data class KittenWordTiming(
    val startChar: Int,
    val endChar: Int,
    val startMs: Long,
    val endMs: Long
)

data class KittenSynthesisResult(
    val samples: FloatArray,
    val wordTimings: List<KittenWordTiming>
)

/**
 * On-device Kitten TTS 2 Nano inference through ONNX Runtime (24 kHz mono float output).
 * Model inputs: input_ids [1, T] int64, style [1, 256] float32, speed [1] float32.
 * Model outputs: waveform [N] float32, durations [T] int64.
 */
class KittenTtsEngine(
    private val modelDir: File,
    private val lang: String,
    private val context: Context? = null
) : AutoCloseable {

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val vocab: Map<String, Long>
    private val voicePacks: Map<String, FloatArray>
    private val idsName: String
    private val styleName: String
    private val speedName: String

    init {
        val modelFile = File(modelDir, modelFileName(lang))
        require(modelFile.isFile) { "Modelo Kitten ausente: ${modelFile.name}" }
        val vocabFile = File(modelDir, "vocab.json")
        require(vocabFile.isFile) { "Vocabulário Kitten ausente." }
        val voicesFile = File(modelDir, voicesFileName(lang))
        require(voicesFile.isFile) { "Pacote de vozes Kitten ausente." }
        vocab = KittenVoicePack.loadVocab(vocabFile)
        voicePacks = KittenVoicePack.loadVoicePacks(voicesFile)
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        session = env.createSession(modelFile.absolutePath, options)
        val names = session.inputNames.toList()
        idsName = names.firstOrNull { it == "input_ids" } ?: names.getOrNull(0) ?: "input_ids"
        styleName = names.firstOrNull { it == "style" } ?: names.getOrNull(1) ?: "style"
        speedName = names.firstOrNull { it == "speed" } ?: names.getOrNull(2) ?: "speed"
    }

    fun availableVoiceKeys(): Set<String> = voicePacks.keys

    fun synthesize(text: String, voiceKey: String, speed: Float = 1.0f): KittenSynthesisResult {
        // Kitten TTS 2 was trained on full-sentence espeak-ng phonemes for non-English languages.
        // Phonemizing whole sentences preserves Portuguese clitic reduction (e/o/a/é/à),
        // cross-word voicing/liaison, and sentence-level stress.
        val chunks = if (context != null) {
            KittenVoicePack.prepareChunksWithEspeak(text, lang, context, vocab)
                ?: run {
                    Log.w("KittenTtsEngine", "espeak-ng unavailable; using fallback phonemizer for lang=$lang")
                    KittenVoicePack.prepareFallbackChunks(text, lang, vocab)
                }
        } else {
            KittenVoicePack.prepareFallbackChunks(text, lang, vocab)
        }
        if (chunks.isEmpty()) return KittenSynthesisResult(FloatArray(0), emptyList())
        val pack = voicePacks[voiceKey.lowercase()]
            ?: voicePacks.values.firstOrNull()
            ?: error("Pacote de vozes Kitten vazio.")
        val outChunks = ArrayList<FloatArray>(chunks.size)
        val timings = ArrayList<KittenWordTiming>()
        var timelineSamples = 0L
        var emittedAny = false
        for (tokenized in chunks) {
            if (tokenized.tokens.size <= 3) continue
            val style = KittenVoicePack.styleFor(pack, tokenized.tokens.size)
            val (waveform, durations) = runModel(tokenized.tokens, style, speed.coerceIn(0.5f, 2.0f))
            if (waveform.isEmpty()) continue
            if (emittedAny) timelineSamples += KittenVoicePack.GAP_SAMPLES
            val processed = KittenVoicePack.processChunkWithMeta(
                waveform = waveform,
                durations = durations,
                keepStart = outChunks.isEmpty()
            )
            if (processed.samples.isEmpty()) continue
            val prefixFrames = LongArray(tokenized.tokens.size + 1)
            for (i in tokenized.tokens.indices) {
                val d = if (i < durations.size) durations[i].coerceIn(0L, 100_000L) else 0L
                prefixFrames[i + 1] = prefixFrames[i] + d
            }
            val spf = processed.samplesPerFrame.coerceAtLeast(1)
            val maxSample = processed.samples.size.toLong()
            for (word in tokenized.words) {
                val range = word.tokenRange
                val a = range.first.coerceIn(0, tokenized.tokens.size)
                val b = (range.last + 1).coerceIn(a, tokenized.tokens.size)
                val startSample = (prefixFrames[a] * spf - processed.leadTrimSamples).coerceIn(0L, maxSample)
                val endSample = (prefixFrames[b] * spf - processed.leadTrimSamples).coerceIn(startSample, maxSample)
                val startMs = ((timelineSamples + startSample) * 1000L) / KittenVoicePack.SAMPLE_RATE
                val endMs = ((timelineSamples + endSample) * 1000L) / KittenVoicePack.SAMPLE_RATE
                timings.add(
                    KittenWordTiming(
                        startChar = word.textRange.first,
                        endChar = word.textRange.last + 1,
                        startMs = startMs,
                        endMs = maxOf(endMs, startMs + 15L)
                    )
                )
            }
            outChunks.add(processed.samples)
            timelineSamples += processed.samples.size
            emittedAny = true
        }
        if (outChunks.isEmpty()) return KittenSynthesisResult(FloatArray(0), emptyList())
        return KittenSynthesisResult(
            samples = KittenVoicePack.joinChunks(outChunks),
            wordTimings = timings.sortedBy { it.startMs }
        )
    }

    private fun runModel(tokens: LongArray, style: FloatArray, speed: Float): Pair<FloatArray, LongArray> {
        val idsTensor = OnnxTensor.createTensor(
            env, LongBuffer.wrap(tokens), longArrayOf(1, tokens.size.toLong())
        )
        val styleTensor = OnnxTensor.createTensor(
            env, FloatBuffer.wrap(style), longArrayOf(1, KittenVoicePack.STYLE_DIM.toLong())
        )
        val speedTensor = OnnxTensor.createTensor(
            env, FloatBuffer.wrap(floatArrayOf(speed)), longArrayOf(1)
        )
        try {
            val inputs = mapOf(idsName to idsTensor, styleName to styleTensor, speedName to speedTensor)
            session.run(inputs).use { result ->
                val waveform = flattenFloats((result.get(0) as OnnxTensor).value)
                val durations = flattenLongs((result.get(1) as OnnxTensor).value)
                return waveform to durations
            }
        } finally {
            idsTensor.close()
            styleTensor.close()
            speedTensor.close()
        }
    }

    private fun flattenFloats(value: Any?): FloatArray = when (value) {
        is FloatArray -> value
        is Array<*> -> {
            val parts = value.map { flattenFloats(it) }
            val out = FloatArray(parts.sumOf { it.size })
            var pos = 0
            parts.forEach { p -> System.arraycopy(p, 0, out, pos, p.size); pos += p.size }
            out
        }
        is FloatBuffer -> {
            val copy = value.duplicate()
            val out = FloatArray(copy.remaining())
            copy.get(out)
            out
        }
        else -> FloatArray(0)
    }

    private fun flattenLongs(value: Any?): LongArray = when (value) {
        is LongArray -> value
        is IntArray -> LongArray(value.size) { value[it].toLong() }
        is Array<*> -> {
            val parts = value.map { flattenLongs(it) }
            val out = LongArray(parts.sumOf { it.size })
            var pos = 0
            parts.forEach { p -> System.arraycopy(p, 0, out, pos, p.size); pos += p.size }
            out
        }
        is LongBuffer -> {
            val copy = value.duplicate()
            val out = LongArray(copy.remaining())
            copy.get(out)
            out
        }
        else -> LongArray(0)
    }

    override fun close() {
        runCatching { session.close() }
    }

    companion object {
        fun modelFileName(lang: String): String = "kitten_tts_2_nano_${lang.lowercase()}.onnx"
        fun voicesFileName(lang: String): String = "voices_${lang.lowercase()}.npz"

        fun isValidDir(dir: File, lang: String = "pt"): Boolean {
            if (!dir.isDirectory) return false
            val model = File(dir, modelFileName(lang))
            val vocab = File(dir, "vocab.json")
            val voices = File(dir, voicesFileName(lang))
            return model.isFile && model.length() > 10_000_000L &&
                vocab.isFile && vocab.length() > 200L &&
                voices.isFile && voices.length() > 1_000_000L
        }
    }
}
