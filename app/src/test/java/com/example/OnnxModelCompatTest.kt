package com.example

import com.example.engine.AudioExportEngine
import com.example.engine.OfflineNeuralTtsEngine
import com.example.engine.OfflineNeuralVoiceCatalog
import com.example.engine.OnnxCompatResult
import com.example.engine.OnnxModelCompat
import com.example.engine.OnnxOpsetImport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class OnnxModelCompatTest {

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
    }

    private fun writeTag(out: ByteArrayOutputStream, fieldNumber: Int, wireType: Int) {
        writeVarint(out, ((fieldNumber.toLong()) shl 3) or wireType.toLong())
    }

    private fun buildOpsetBytes(domain: String, version: Long): ByteArray {
        val out = ByteArrayOutputStream()
        if (domain.isNotEmpty()) {
            val dBytes = domain.toByteArray(StandardCharsets.UTF_8)
            writeTag(out, 1, 2)
            writeVarint(out, dBytes.size.toLong())
            out.write(dBytes)
        }
        writeTag(out, 2, 0)
        writeVarint(out, version)
        return out.toByteArray()
    }

    private fun buildMinimalOnnxModel(
        irVersion: Long,
        irAtStart: Boolean = true,
        graphPayloadSize: Int = 65_536,
        opsets: List<Pair<String, Long>> = listOf("" to 17L, "ai.onnx.ml" to 3L)
    ): Pair<ByteArray, Int> {
        val out = ByteArrayOutputStream()
        var irValueOffset = -1
        if (irAtStart) {
            writeTag(out, 1, 0)
            irValueOffset = out.size()
            writeVarint(out, irVersion)
        }
        // producer_name (field 2, string)
        val producer = "pytorch".toByteArray(StandardCharsets.UTF_8)
        writeTag(out, 2, 2)
        writeVarint(out, producer.size.toLong())
        out.write(producer)

        // Unknown fixed64 (field 30) and fixed32 (field 31) to verify wire-type skipping
        writeTag(out, 30, 1)
        out.write(ByteArray(8) { 0x5A })
        writeTag(out, 31, 5)
        out.write(ByteArray(4) { 0x3C })

        if (!irAtStart) {
            writeTag(out, 1, 0)
            irValueOffset = out.size()
            writeVarint(out, irVersion)
        }

        // graph (field 7, large length-delimited payload skipped in O(1))
        val graph = ByteArray(graphPayloadSize) { i -> ((i * 31) and 0xFF).toByte() }
        writeTag(out, 7, 2)
        writeVarint(out, graph.size.toLong())
        out.write(graph)

        // opset_import (field 8, repeated OperatorSetIdProto)
        for ((domain, version) in opsets) {
            val opBytes = buildOpsetBytes(domain, version)
            writeTag(out, 8, 2)
            writeVarint(out, opBytes.size.toLong())
            out.write(opBytes)
        }
        return out.toByteArray() to irValueOffset
    }

    @Test
    fun patchIrVersionIfNeeded_downgradesIr10AtOffset0WithoutAlteringOtherBytes() {
        val dir = Files.createTempDirectory("onnx_compat_test").toFile()
        try {
            val file = File(dir, "encoder.onnx")
            val (raw, irOffset) = buildMinimalOnnxModel(irVersion = 10L, irAtStart = true)
            file.writeBytes(raw)

            val res = OnnxModelCompat.patchIrVersionIfNeeded(file, maxIrVersion = 9)
            assertTrue(res.patched)
            assertEquals(10L, res.originalIrVersion)
            assertEquals(9L, res.finalIrVersion)
            assertNull(res.error)
            assertEquals(
                listOf(OnnxOpsetImport("", 17L), OnnxOpsetImport("ai.onnx.ml", 3L)),
                res.opsets
            )

            val expected = raw.copyOf()
            expected[irOffset] = 9
            assertArrayEquals(expected, file.readBytes())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun patchIrVersionIfNeeded_downgradesIr11AfterOtherWireTypes() {
        val dir = Files.createTempDirectory("onnx_compat_mid").toFile()
        try {
            val file = File(dir, "lm_main.int8.onnx")
            val (raw, irOffset) = buildMinimalOnnxModel(
                irVersion = 11L,
                irAtStart = false,
                opsets = listOf("ai.onnx" to 20L)
            )
            file.writeBytes(raw)

            val res = OnnxModelCompat.patchIrVersionIfNeeded(file, maxIrVersion = 9)
            assertTrue(res.patched)
            assertEquals(11L, res.originalIrVersion)
            assertEquals(9L, res.finalIrVersion)
            assertEquals(listOf(OnnxOpsetImport("ai.onnx", 20L)), res.opsets)

            val expected = raw.copyOf()
            expected[irOffset] = 9
            assertArrayEquals(expected, file.readBytes())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun patchIrVersionIfNeeded_leavesSupportedIrAndHandlesCorruptFiles() {
        val dir = Files.createTempDirectory("onnx_compat_edge").toFile()
        try {
            val okFile = File(dir, "decoder.int8.onnx")
            val (raw9, _) = buildMinimalOnnxModel(irVersion = 9L)
            okFile.writeBytes(raw9)
            val okRes = OnnxModelCompat.patchIrVersionIfNeeded(okFile, maxIrVersion = 9)
            assertFalse(okRes.patched)
            assertEquals(9L, okRes.finalIrVersion)
            assertArrayEquals(raw9, okFile.readBytes())

            val emptyFile = File(dir, "empty.onnx").apply { writeBytes(ByteArray(0)) }
            val emptyRes = OnnxModelCompat.patchIrVersionIfNeeded(emptyFile)
            assertFalse(emptyRes.patched)
            assertNotNull(emptyRes.error)

            val truncated = File(dir, "truncated.onnx").apply {
                writeBytes(byteArrayOf(0x3A, 0x64, 0x01, 0x02)) // field 7 len 100 but only 2 bytes
            }
            val truncBytesBefore = truncated.readBytes()
            val truncRes = OnnxModelCompat.patchIrVersionIfNeeded(truncated)
            assertFalse(truncRes.patched)
            assertNotNull(truncRes.error)
            assertArrayEquals(truncBytesBefore, truncated.readBytes())

            val jsonFile = File(dir, "vocab.json").apply { writeText("""{"a":1}""") }
            val dirResults = OnnxModelCompat.ensureDirectoryIrCompatible(dir)
            assertEquals(3, dirResults.size)
            assertEquals("""{"a":1}""", jsonFile.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun parseMaxSupportedIrVersion_andUnsupportedOpsetDetection() {
        val exactError = "OfflineTts_newFromFile: Load model from /data/user/0/app/files/neural_tts/pocket_lang_pt/encoder.onnx failed: Unsupported model IR version: 10, max supported IR version: 9"
        assertEquals(9, OnnxModelCompat.parseMaxSupportedIrVersion(exactError))
        assertEquals(8, OnnxModelCompat.parseMaxSupportedIrVersion("max supported IR version: 8"))
        assertNull(OnnxModelCompat.parseMaxSupportedIrVersion("random error"))

        val results = listOf(
            OnnxCompatResult("encoder.onnx", 10, 9, listOf(OnnxOpsetImport("", 17), OnnxOpsetImport("ai.onnx.ml", 25)), true),
            OnnxCompatResult("lm_main.int8.onnx", 10, 9, listOf(OnnxOpsetImport("ai.onnx", 21)), true)
        )
        assertEquals("lm_main.int8.onnx" to 21L, OnnxModelCompat.findUnsupportedDefaultOpset(results, maxOpset = 20))
        assertNull(OnnxModelCompat.findUnsupportedDefaultOpset(results.take(1), maxOpset = 20))
    }

    @Test
    fun pocketLockKeys_sharePerLanguageLockBetweenPresetAndClone() {
        val ptPreset = OfflineNeuralTtsEngine.resolveSynthesisLockKey("pocket:rafael")
        val ptClone = OfflineNeuralTtsEngine.resolveSynthesisLockKey("clone:abc123", cloneLanguageCode = "pt-BR")
        val enPreset = OfflineNeuralTtsEngine.resolveSynthesisLockKey("pocket:alba_casual")
        val unknownClone = OfflineNeuralTtsEngine.resolveSynthesisLockKey("clone:abc123")

        assertEquals("pocket:pt", ptPreset)
        assertEquals(ptPreset, ptClone)
        assertEquals("pocket:en", enPreset)
        assertEquals("pocket:clone", unknownClone)
        assertFalse(OfflineNeuralVoiceCatalog.isPocketLanguageSupported("nl-NL"))
        assertTrue(OfflineNeuralVoiceCatalog.isPocketLanguageSupported("pt-BR"))
    }

    @Test
    fun selectHaexPocketLanguageSource_matchesStrictSegmentsAndPrefersInt8() {
        val tree = listOf(
            "README.md",
            "prompt.onnx",
            "encoder.onnx",
            "en/encoder.onnx",
            "pt/config.json",
            "pt/lm_flow.onnx",
            "pt/lm_flow.int8.onnx",
            "pt/lm_main.int8.onnx",
            "pt/encoder.onnx",
            "pt/encoder.int8.onnx",
            "pt/decoder.int8.onnx",
            "pt/decoder.onnx",
            "pt/text_conditioner.onnx",
            "pt/vocab.json",
            "pt/token_scores.json",
            "es/vocab.json"
        )
        val ptSel = OfflineNeuralTtsEngine.selectHaexPocketLanguageSource(tree, "pt-BR")
        assertNull(ptSel.archivePath)
        assertEquals(
            listOf(
                "pt/lm_flow.int8.onnx",
                "pt/lm_main.int8.onnx",
                "pt/encoder.onnx",
                "pt/decoder.int8.onnx",
                "pt/text_conditioner.onnx",
                "pt/vocab.json",
                "pt/token_scores.json"
            ),
            ptSel.directFiles
        )

        // Incomplete language (es) and unsupported language (nl) return empty selection
        assertTrue(OfflineNeuralTtsEngine.selectHaexPocketLanguageSource(tree, "es").directFiles.isEmpty())
        assertTrue(OfflineNeuralTtsEngine.selectHaexPocketLanguageSource(tree, "nl").directFiles.isEmpty())

        // Archive takes precedence when present
        val withArchive = tree + listOf("releases/pocket-tts-fr-int8.tar.bz2")
        val frSel = OfflineNeuralTtsEngine.selectHaexPocketLanguageSource(withArchive, "fr-FR")
        assertEquals("releases/pocket-tts-fr-int8.tar.bz2", frSel.archivePath)
    }

    @Test
    fun formatPocketLoadError_returnsFriendlyPortugueseDiagnostics() {
        val compat = listOf(
            OnnxCompatResult("lm_main.int8.onnx", 10, 9, listOf(OnnxOpsetImport("", 21)), true)
        )
        val opsetMsg = OfflineNeuralTtsEngine.formatPocketLoadError("ValidateOpsetForDomain: opset 21", compat)
        assertTrue(opsetMsg.contains("lm_main.int8.onnx"))
        assertTrue(opsetMsg.contains("21"))

        val irMsg = OfflineNeuralTtsEngine.formatPocketLoadError(
            "Unsupported model IR version: 10, max supported IR version: 9",
            listOf(OnnxCompatResult("encoder.onnx", 10, 10, emptyList(), false))
        )
        assertTrue(irMsg.contains("encoder.onnx"))
        assertFalse(irMsg.contains("/home/runner"))
    }

    @Test
    fun parseWavPcm_supports24BitExtensibleFloatAndRejectsCompressed() {
        // 24-bit signed PCM mono, 2 samples: 0x123456 -> 0x1234, 0x800000 -> -32768
        val pcm24Data = byteArrayOf(0x56, 0x34, 0x12, 0x00, 0x00, 0x80.toByte())
        val wav24 = buildWav(audioFormat = 1, channels = 1, sampleRate = 24_000, bitsPerSample = 24, data = pcm24Data)
        val decoded24 = AudioExportEngine.parseWavPcm(wav24)
        assertNotNull(decoded24)
        assertEquals(24_000, decoded24!!.sampleRate)
        assertEquals(2, decoded24.samples.size)
        assertEquals(0x1234.toShort(), decoded24.samples[0])
        assertEquals(Short.MIN_VALUE, decoded24.samples[1])

        // WAVE_FORMAT_EXTENSIBLE (0xFFFE) with subFormat = 3 (IEEE float 32-bit)
        val floatBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        floatBuf.putFloat(0.5f)
        floatBuf.putFloat(-1.0f)
        val wavExt = buildExtensibleWav(subFormat = 3, sampleRate = 24_000, bitsPerSample = 32, data = floatBuf.array())
        val decodedExt = AudioExportEngine.parseWavPcm(wavExt)
        assertNotNull(decodedExt)
        assertEquals(2, decodedExt!!.samples.size)
        assertEquals((0.5f * 32767f).toInt().toShort(), decodedExt.samples[0])
        assertEquals((-32767).toShort(), decodedExt.samples[1])

        // Compressed WAV (mu-law = 7) must return null so MediaCodec handles it
        val wavMulaw = buildWav(audioFormat = 7, channels = 1, sampleRate = 8_000, bitsPerSample = 8, data = ByteArray(16))
        assertNull(AudioExportEngine.parseWavPcm(wavMulaw))
    }

    private fun buildWav(audioFormat: Int, channels: Int, sampleRate: Int, bitsPerSample: Int, data: ByteArray): ByteArray {
        val total = 44 + data.size
        val bb = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(StandardCharsets.US_ASCII))
        bb.putInt(36 + data.size)
        bb.put("WAVE".toByteArray(StandardCharsets.US_ASCII))
        bb.put("fmt ".toByteArray(StandardCharsets.US_ASCII))
        bb.putInt(16)
        bb.putShort(audioFormat.toShort())
        bb.putShort(channels.toShort())
        bb.putInt(sampleRate)
        bb.putInt(sampleRate * channels * (bitsPerSample / 8))
        bb.putShort((channels * (bitsPerSample / 8)).toShort())
        bb.putShort(bitsPerSample.toShort())
        bb.put("data".toByteArray(StandardCharsets.US_ASCII))
        bb.putInt(data.size)
        bb.put(data)
        return bb.array()
    }

    private fun buildExtensibleWav(subFormat: Int, sampleRate: Int, bitsPerSample: Int, data: ByteArray): ByteArray {
        val fmtSize = 40
        val bb = ByteBuffer.allocate(12 + 8 + fmtSize + 8 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(StandardCharsets.US_ASCII))
        bb.putInt(4 + 8 + fmtSize + 8 + data.size)
        bb.put("WAVE".toByteArray(StandardCharsets.US_ASCII))
        bb.put("fmt ".toByteArray(StandardCharsets.US_ASCII))
        bb.putInt(fmtSize)
        bb.putShort(0xFFFE.toShort())
        bb.putShort(1)
        bb.putInt(sampleRate)
        bb.putInt(sampleRate * (bitsPerSample / 8))
        bb.putShort((bitsPerSample / 8).toShort())
        bb.putShort(bitsPerSample.toShort())
        bb.putShort(22) // cbSize
        bb.putShort(bitsPerSample.toShort()) // validBitsPerSample
        bb.putInt(0) // channelMask
        bb.putShort(subFormat.toShort()) // SubFormat tag (bytes 24..25)
        bb.put(ByteArray(14)) // rest of GUID
        bb.put("data".toByteArray(StandardCharsets.US_ASCII))
        bb.putInt(data.size)
        bb.put(data)
        return bb.array()
    }
}
