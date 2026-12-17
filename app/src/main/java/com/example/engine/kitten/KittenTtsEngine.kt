package com.example.engine.kitten

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * On-device Kitten TTS 2 Nano inference through ONNX Runtime (24 kHz mono float output).
 * Model inputs: input_ids [1, T] int64, style [1, 256] float32, speed [1] float32.
 * Model outputs: waveform [N] float32, durations [T] int64.
 */
class KittenTtsEngine(private val modelDir: File, private val lang: String) : AutoCloseable {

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
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        session = env.createSession(modelFile.absolutePath, options)
        val names = session.inputNames.toList()
        idsName = names.firstOrNull { it == "input_ids" } ?: names.getOrNull(0) ?: "input_ids"
        styleName = names.firstOrNull { it == "style" } ?: names.getOrNull(1) ?: "style"
        speedName = names.firstOrNull { it == "speed" } ?: names.getOrNull(2) ?: "speed"
    }

    fun availableVoiceKeys(): Set<String> = voicePacks.keys

    fun synthesize(text: String, voiceKey: String, speed: Float = 1.0f): FloatArray {
        val ipa = KittenVoicePack.phonemizePt(text)
        if (ipa.isBlank()) return FloatArray(0)
        val pack = voicePacks[voiceKey.lowercase()]
            ?: voicePacks.values.firstOrNull()
            ?: error("Pacote de vozes Kitten vazio.")
        val chunks = KittenVoicePack.wrapPhonemes(ipa)
        val out = ArrayList<FloatArray>(chunks.size)
        for (chunk in chunks) {
            val tokens = KittenVoicePack.buildTokens(chunk, vocab)
            if (tokens.size <= 3) continue
            val style = KittenVoicePack.styleFor(pack, tokens.size)
            val (waveform, durations) = runModel(tokens, style, speed.coerceIn(0.5f, 2.0f))
            if (waveform.isEmpty()) continue
            out.add(KittenVoicePack.processChunk(waveform, durations, keepStart = out.isEmpty()))
        }
        return KittenVoicePack.joinChunks(out)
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
