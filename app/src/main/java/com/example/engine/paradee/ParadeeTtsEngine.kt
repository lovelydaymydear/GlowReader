package com.example.engine.paradee

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import java.io.File
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer

/**
 * Standalone on-device Paradee-8M inference engine via ONNX Runtime (24 kHz mono float output).
 *
 * Supports both verified Paradee-8M ONNX contracts transparently by inspecting session inputs:
 * - Single-voice per-file models (e.g. `eraldohug/Paradee-8M-PtBr`): `input_ids` [1, T] int64, `speed` [1] float32.
 * - Multi-voice v1.3 unified models (`sahilmahendrakar/Paradee-8M-v1.3`): adds `voice` [1] int64
 *   (index into `config.json`'s `voices` array).
 */
class ParadeeTtsEngine(
    private val modelFile: File,
    private val configFile: File,
    private val context: Context? = null
) : AutoCloseable {

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val config: ParadeeVoicePack.ParadeeConfig
    private val idsName: String
    private val speedName: String?
    private val speedRank: Int
    private val voiceName: String?
    private val voiceIsInt32: Boolean
    private val voiceRank: Int

    val sampleRate: Int get() = config.sampleRate

    init {
        require(modelFile.isFile && modelFile.length() >= MIN_MODEL_BYTES) {
            "Modelo Paradee-8M ausente ou incompleto: ${modelFile.name}"
        }
        require(configFile.isFile && configFile.length() >= MIN_CONFIG_BYTES) {
            "Arquivo config.json do Paradee-8M ausente ou incompleto."
        }
        config = ParadeeVoicePack.loadConfig(configFile)
        require(config.vocab.isNotEmpty()) {
            "Vocabulário vazio no config.json do Paradee-8M."
        }

        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        session = env.createSession(modelFile.absolutePath, options)

        val names = session.inputNames.toList()
        idsName = names.firstOrNull { it == "input_ids" }
            ?: names.firstOrNull { it.contains("input", ignoreCase = true) || it.contains("token", ignoreCase = true) }
            ?: names.firstOrNull()
            ?: "input_ids"

        speedName = names.firstOrNull { it == "speed" }
            ?: names.firstOrNull { it.contains("speed", ignoreCase = true) }
        speedRank = (speedName?.let { session.inputInfo[it]?.info } as? TensorInfo)?.shape?.size ?: 1

        voiceName = names.firstOrNull { it == "voice" }
            ?: names.firstOrNull {
                it.equals("sid", ignoreCase = true) ||
                    it.equals("speaker_id", ignoreCase = true) ||
                    it.equals("speaker", ignoreCase = true)
            }
        val voiceInfo = voiceName?.let { session.inputInfo[it]?.info } as? TensorInfo
        voiceIsInt32 = voiceInfo?.type == OnnxJavaType.INT32
        voiceRank = voiceInfo?.shape?.size ?: 1
    }

    fun synthesize(
        text: String,
        lang: String,
        voiceKey: String,
        fallbackVoiceIndex: Int = 0,
        speed: Float = 1.0f,
        gapSamples: Int = ParadeeVoicePack.GAP_SAMPLES
    ): FloatArray {
        val clauses = ParadeeVoicePack.prepareClausesWithEspeak(
            normalizedText = text,
            lang = lang,
            context = context,
            vocab = config.vocab,
            streaming = false
        )
        if (clauses.isEmpty()) return FloatArray(0)
        val voiceIdx = ParadeeVoicePack.resolveVoiceIndex(config, voiceKey, fallbackVoiceIndex)
        val safeSpeed = speed.coerceIn(0.60f, 2.0f)
        val outChunks = ArrayList<FloatArray>(clauses.size)
        for (clause in clauses) {
            val raw = runModel(clause.tokens, safeSpeed, voiceIdx)
            if (raw.isEmpty()) continue
            val processed = ParadeeVoicePack.postProcessChunk(raw, config.sampleRate)
            if (processed.isNotEmpty()) outChunks.add(processed)
        }
        return ParadeeVoicePack.joinChunks(outChunks, gapSamples)
    }

    fun prepareStreamingClauses(text: String, lang: String): List<ParadeeVoicePack.TokenizedClause> =
        ParadeeVoicePack.prepareClausesWithEspeak(
            normalizedText = text,
            lang = lang,
            context = context,
            vocab = config.vocab,
            streaming = true
        )

    fun synthesizeClause(
        clause: ParadeeVoicePack.TokenizedClause,
        voiceKey: String,
        fallbackVoiceIndex: Int = 0,
        speed: Float = 1.0f
    ): FloatArray {
        val voiceIdx = ParadeeVoicePack.resolveVoiceIndex(config, voiceKey, fallbackVoiceIndex)
        val raw = runModel(clause.tokens, speed.coerceIn(0.60f, 2.0f), voiceIdx)
        if (raw.isEmpty()) return FloatArray(0)
        return ParadeeVoicePack.postProcessChunk(raw, config.sampleRate)
    }

    private fun runModel(tokens: LongArray, speed: Float, voiceIndex: Int): FloatArray {
        val created = ArrayList<OnnxTensor>(3)
        val inputs = LinkedHashMap<String, OnnxTensor>(3)
        try {
            val idsTensor = OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(tokens),
                longArrayOf(1L, tokens.size.toLong())
            )
            created.add(idsTensor)
            inputs[idsName] = idsTensor

            if (speedName != null) {
                val shape = when (speedRank) {
                    0 -> longArrayOf()
                    2 -> longArrayOf(1L, 1L)
                    else -> longArrayOf(1L)
                }
                val speedTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(speed)), shape)
                created.add(speedTensor)
                inputs[speedName] = speedTensor
            }

            if (voiceName != null) {
                val shape = when (voiceRank) {
                    0 -> longArrayOf()
                    2 -> longArrayOf(1L, 1L)
                    else -> longArrayOf(1L)
                }
                val voiceTensor = if (voiceIsInt32) {
                    OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(voiceIndex)), shape)
                } else {
                    OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(voiceIndex.toLong())), shape)
                }
                created.add(voiceTensor)
                inputs[voiceName] = voiceTensor
            }

            session.run(inputs).use { result ->
                val tensor = result.get(0) as? OnnxTensor ?: return FloatArray(0)
                return flattenFloats(tensor.value)
            }
        } finally {
            created.forEach { t -> runCatching { t.close() } }
        }
    }

    private fun flattenFloats(value: Any?): FloatArray = when (value) {
        is FloatArray -> value
        is Array<*> -> {
            val parts = value.map { flattenFloats(it) }
            val out = FloatArray(parts.sumOf { it.size })
            var pos = 0
            parts.forEach { p ->
                System.arraycopy(p, 0, out, pos, p.size)
                pos += p.size
            }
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

    override fun close() {
        runCatching { session.close() }
    }

    companion object {
        const val CONFIG_FILE_NAME = "config.json"
        const val MIN_MODEL_BYTES = 2_000_000L
        const val MIN_CONFIG_BYTES = 100L

        fun isValidModelInDir(dir: File, modelFileName: String): Boolean {
            if (!dir.isDirectory || modelFileName.isBlank()) return false
            val model = File(dir, modelFileName)
            val config = File(dir, CONFIG_FILE_NAME)
            return model.isFile && model.length() >= MIN_MODEL_BYTES &&
                config.isFile && config.length() >= MIN_CONFIG_BYTES
        }
    }
}
