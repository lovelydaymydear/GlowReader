package com.example

import com.example.engine.AudioExportEngine
import com.example.engine.MicrosoftTtsClient
import com.example.engine.Mp3Encoder
import com.example.engine.PdfLayoutExtractor
import com.example.engine.SegmentRange
import com.example.engine.TtsAudiobookManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class AudioExportEncoderTest {

    @Test
    fun mp3Encoder_producesValidId3AndMpeg1Layer3Frames() {
        val sampleRate = 44100
        val totalSamples = 1152 * 4 // 4 full MP3 frames
        val pcm = ShortArray(totalSamples) { i ->
            val phase = 2.0 * PI * 440.0 * i / sampleRate
            (sin(phase) * 14000.0).toInt().toShort()
        }

        val baos = ByteArrayOutputStream()
        var lastProgress = 0f
        Mp3Encoder().encodePcmStream(
            pcmMono44100 = pcm,
            output = baos,
            id3Title = "Capítulo Um",
            id3Artist = "Autor Teste",
            onProgress = { p -> lastProgress = p }
        )

        val bytes = baos.toByteArray()
        assertTrue("MP3 output should not be empty", bytes.size > 1600)
        assertEquals(1f, lastProgress, 0.01f)

        // Verify ID3v2.3 header
        assertEquals('I'.code.toByte(), bytes[0])
        assertEquals('D'.code.toByte(), bytes[1])
        assertEquals('3'.code.toByte(), bytes[2])
        assertEquals(3.toByte(), bytes[3])

        val id3BodySize = ((bytes[6].toInt() and 0x7F) shl 21) or
            ((bytes[7].toInt() and 0x7F) shl 14) or
            ((bytes[8].toInt() and 0x7F) shl 7) or
            (bytes[9].toInt() and 0x7F)
        val firstFrameOffset = 10 + id3BodySize

        assertTrue("First MPEG frame offset within output", firstFrameOffset + 4 < bytes.size)
        // MPEG-1 Layer III no-CRC frame sync: 0xFF 0xFB
        assertEquals(0xFF, bytes[firstFrameOffset].toInt() and 0xFF)
        assertEquals(0xFB, bytes[firstFrameOffset + 1].toInt() and 0xFF)

        // Check bitrate index (9 = 128kbps) and samplerate index (0 = 44100Hz)
        val headerByte2 = bytes[firstFrameOffset + 2].toInt() and 0xFF
        val bitrateIdx = (headerByte2 ushr 4) and 0x0F
        val sampleRateIdx = (headerByte2 ushr 2) and 0x03
        assertEquals(9, bitrateIdx)
        assertEquals(0, sampleRateIdx)

        // Count consecutive valid MPEG-1 Layer III frame headers across entire stream
        var offset = firstFrameOffset
        var frameCount = 0
        while (offset + 4 <= bytes.size) {
            assertEquals("Expected frame sync byte 0 at $offset", 0xFF, bytes[offset].toInt() and 0xFF)
            assertEquals("Expected frame sync byte 1 at $offset", 0xFB, bytes[offset + 1].toInt() and 0xFF)
            val pad = ((bytes[offset + 2].toInt() and 0xFF) ushr 1) and 1
            val frameLen = 417 + pad
            offset += frameLen
            frameCount++
        }
        assertEquals(4, frameCount)
        assertEquals(bytes.size, offset)
    }

    @Test
    fun mp3Encoder_producesValidMpeg2Layer3Frames24k64k() {
        val sampleRate = 24000
        val totalSamples = 576 * 5 // 5 full MPEG-2 LSF frames
        val pcm = ShortArray(totalSamples) { i ->
            val phase = 2.0 * PI * 440.0 * i / sampleRate
            (sin(phase) * 14000.0).toInt().toShort()
        }

        val baos = ByteArrayOutputStream()
        var lastProgress = 0f
        Mp3Encoder().encodePcm24kToMp364k(
            pcmMono24000 = pcm,
            output = baos,
            id3Title = "Capítulo Compacto",
            id3Artist = "Autor Teste",
            onProgress = { p -> lastProgress = p }
        )

        val bytes = baos.toByteArray()
        assertEquals(1f, lastProgress, 0.01f)
        val id3BodySize = ((bytes[6].toInt() and 0x7F) shl 21) or
            ((bytes[7].toInt() and 0x7F) shl 14) or
            ((bytes[8].toInt() and 0x7F) shl 7) or
            (bytes[9].toInt() and 0x7F)
        val firstFrameOffset = 10 + id3BodySize
        // Exact frame size for MPEG-2 LSF 24 kHz @ 64 kbps = 192 bytes * 5 = 960 bytes
        assertEquals(firstFrameOffset + 192 * 5, bytes.size)

        var offset = firstFrameOffset
        var frameCount = 0
        while (offset + 4 <= bytes.size) {
            // MPEG-2 LSF Layer III no-CRC sync: 0xFF 0xF3
            assertEquals("Expected sync byte 0 at $offset", 0xFF, bytes[offset].toInt() and 0xFF)
            assertEquals("Expected sync byte 1 at $offset", 0xF3, bytes[offset + 1].toInt() and 0xFF)
            val b2 = bytes[offset + 2].toInt() and 0xFF
            val bitrateIdx = (b2 ushr 4) and 0x0F
            val sampleRateIdx = (b2 ushr 2) and 0x03
            val pad = (b2 ushr 1) and 1
            assertEquals(8, bitrateIdx)    // 64 kbps
            assertEquals(1, sampleRateIdx) // 24000 Hz
            assertEquals(0, pad)
            offset += 192
            frameCount++
        }
        assertEquals(5, frameCount)
    }

    @Test
    fun audioExportEngine_downsamples48kBytesTo24kShorts() {
        val sampleCount48 = 960
        val bb = ByteBuffer.allocate(sampleCount48 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount48) {
            bb.putShort((i * 10).coerceAtMost(Short.MAX_VALUE.toInt()).toShort())
        }
        val out24 = AudioExportEngine.downsample48kBytesTo24kShorts(bb.array())
        assertEquals(sampleCount48 / 2, out24.size)
        assertEquals(5, out24[0].toInt())
        assertEquals(25, out24[1].toInt())
    }

    @Test
    fun audioExportEngine_parsesDownmixesAndResamplesStereoWav() {
        val srcRate = 22050
        val channels = 2
        val frames = 2205
        val dataSize = frames * channels * 2
        val wavBuffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)

        wavBuffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        wavBuffer.putInt(36 + dataSize)
        wavBuffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        wavBuffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        wavBuffer.putInt(16) // PCM fmt chunk size
        wavBuffer.putShort(1) // PCM format
        wavBuffer.putShort(channels.toShort())
        wavBuffer.putInt(srcRate)
        wavBuffer.putInt(srcRate * channels * 2)
        wavBuffer.putShort((channels * 2).toShort())
        wavBuffer.putShort(16) // bits per sample
        wavBuffer.put("data".toByteArray(Charsets.US_ASCII))
        wavBuffer.putInt(dataSize)

        for (i in 0 until frames) {
            val l = (sin(2.0 * PI * 300.0 * i / srcRate) * 10000.0).toInt().toShort()
            val r = (sin(2.0 * PI * 300.0 * i / srcRate) * 6000.0).toInt().toShort()
            wavBuffer.putShort(l)
            wavBuffer.putShort(r)
        }

        val parsed = AudioExportEngine.parseWavPcm(wavBuffer.array())
        assertNotNull(parsed)
        assertEquals(2, parsed!!.channels)
        assertEquals(srcRate, parsed.sampleRate)
        assertEquals(frames * 2, parsed.samples.size)

        val mono = AudioExportEngine.downmixToMono(parsed.samples, parsed.channels)
        assertEquals(frames, mono.size)

        val resampled = AudioExportEngine.resampleLinear(mono, srcRate, 44100)
        assertEquals(frames * 2, resampled.size)
        assertTrue(resampled.any { it.toInt() != 0 })
    }

    @Test
    fun pdfLayoutExtractor_decodesToUnicodeCMapAndWordBoxes() {
        val cmapStream = """
            /CIDInit /ProcSet findresource begin
            beginbfchar
            <0001> <004F>
            <0002> <006C>
            <0003> <00E1>
            endbfchar
            end
        """.trimIndent()

        val validPageStream = """
            BT
            /F1 14 Tf
            72 720 Td
            [<0001><0002><0003>] TJ
            0 -24 Td
            (GlowReader PDF) Tj
            ET
        """.trimIndent()

        val syntheticPdf = buildString {
            append("%PDF-1.4\n")
            append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
            append("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
            append("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 6 0 R >>\nendobj\n")
            append("4 0 obj\n<< /Type /Font /Subtype /Type0 /ToUnicode 5 0 R >>\nendobj\n")
            append("5 0 obj\n<< /Length ${cmapStream.length} >>\nstream\n$cmapStream\nendstream\nendobj\n")
            append("6 0 obj\n<< /Length ${validPageStream.length} >>\nstream\n$validPageStream\nendstream\nendobj\n")
            append("%%EOF\n")
        }

        val pages = PdfLayoutExtractor.extractPages(syntheticPdf.toByteArray(Charsets.ISO_8859_1))
        assertEquals(1, pages.size)
        val page = pages.first()
        assertTrue("Expected decoded CMap word Olá in '${page.cleanText}'", page.cleanText.contains("Olá"))
        assertTrue("Expected GlowReader PDF in '${page.cleanText}'", page.cleanText.contains("GlowReader PDF"))
        assertTrue("Expected normalized wordBoxes", page.wordBoxes.size >= 3)
        page.wordBoxes.forEach { box ->
            assertTrue("leftNorm in [0,1]", box.leftNorm in 0f..1f)
            assertTrue("topNorm in [0,1]", box.topNorm in 0f..1f)
            assertTrue("width positive", box.rightNorm > box.leftNorm)
            assertTrue("height positive", box.bottomNorm > box.topNorm)
        }
    }

    @Test
    fun ttsSyllableWeight_scalesProportionallyWithWordLengthAndVowels() {
        val shortWord = TtsAudiobookManager.estimateWordSyllableWeight("e")
        val mediumWord = TtsAudiobookManager.estimateWordSyllableWeight("casa")
        val longWord = TtsAudiobookManager.estimateWordSyllableWeight("extraordinariamente")
        assertTrue("short >= 1.0f", shortWord >= 1.0f)
        assertTrue("medium > short", mediumWord > shortWord)
        assertTrue("long > medium * 2", longWord > mediumWord * 2f)
    }

    @Test
    fun audioExportEngine_detectActiveSpeechWindowTrimsSilence() {
        val sampleRate = 22050
        val leadSilenceSamples = (sampleRate * 0.30).toInt() // 300ms silence
        val activeSamples = (sampleRate * 0.40).toInt()      // 400ms tone
        val tailSilenceSamples = (sampleRate * 0.25).toInt() // 250ms silence
        val totalSamples = leadSilenceSamples + activeSamples + tailSilenceSamples
        val dataSize = totalSamples * 2

        val wav = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray(Charsets.US_ASCII))
        wav.putInt(36 + dataSize)
        wav.put("WAVE".toByteArray(Charsets.US_ASCII))
        wav.put("fmt ".toByteArray(Charsets.US_ASCII))
        wav.putInt(16)
        wav.putShort(1)
        wav.putShort(1)
        wav.putInt(sampleRate)
        wav.putInt(sampleRate * 2)
        wav.putShort(2)
        wav.putShort(16)
        wav.put("data".toByteArray(Charsets.US_ASCII))
        wav.putInt(dataSize)

        repeat(leadSilenceSamples) { wav.putShort(0) }
        for (i in 0 until activeSamples) {
            val s = (sin(2.0 * PI * 440.0 * i / sampleRate) * 12000.0).toInt().toShort()
            wav.putShort(s)
        }
        repeat(tailSilenceSamples) { wav.putShort(0) }

        val tmpFile = File.createTempFile("tts_trim_test", ".wav")
        try {
            tmpFile.writeBytes(wav.array())
            val window = AudioExportEngine.detectActiveSpeechWindowMs(tmpFile)
            assertNotNull(window)
            val (startMs, endMs) = window!!
            assertTrue("Expected startMs near 300ms (was $startMs)", startMs in 260L..340L)
            assertTrue("Expected endMs near 700ms (was $endMs)", endMs in 660L..740L)
        } finally {
            tmpFile.delete()
        }
    }

    @Test
    fun ttsDialogueSplit_separatesQuotedAndEmDashDialogueWithExactOffsets() {
        val fullText = "Maria entrou na sala. \"Onde estão todos?\" perguntou ela. — Aqui perto — respondeu João."
        val seg1End = "Maria entrou na sala.".length
        val seg2Start = fullText.indexOf("\"Onde")
        val seg2End = fullText.indexOf("ela.") + 4
        val seg3Start = fullText.indexOf("— Aqui")
        val seg3End = fullText.length

        val rawSegments = listOf(
            SegmentRange(0, 0, seg1End, fullText.substring(0, seg1End)),
            SegmentRange(1, seg2Start, seg2End, fullText.substring(seg2Start, seg2End)),
            SegmentRange(2, seg3Start, seg3End, fullText.substring(seg3Start, seg3End))
        )

        val split = TtsAudiobookManager.splitSegmentsWithDialogue(rawSegments, fullText)
        assertEquals(5, split.size)
        assertEquals(false, split[0].isDialogue)
        assertEquals("Maria entrou na sala.", split[0].text)
        assertEquals(true, split[1].isDialogue)
        assertEquals("\"Onde estão todos?\"", split[1].text)
        assertEquals(false, split[2].isDialogue)
        assertEquals("perguntou ela.", split[2].text)
        assertEquals(true, split[3].isDialogue)
        assertEquals("— Aqui perto", split[3].text)
        assertEquals(false, split[4].isDialogue)
        assertEquals("respondeu João.", split[4].text)

        split.forEach { s ->
            assertEquals(s.text, fullText.substring(s.startChar, s.endChar))
        }
    }

    @Test
    fun microsoftTtsClient_generatesValidSecMsGecTokenAndEscapedSsml() {
        val token1 = MicrosoftTtsClient.computeSecMsGecToken(1_700_000_000L)
        val token2 = MicrosoftTtsClient.computeSecMsGecToken(1_700_000_010L)
        // v2 token format: <16 hex CS64>-<64 hex SHA256>
        assertEquals(81, token1.length)
        assertTrue(Regex("[0-9A-F]{16}-[0-9A-F]{64}").matches(token1))
        assertEquals(
            "2CD23A2CA0B2595A-F3C846C370E05F9CC83ACC5F995C5F5D87A4D0F14CE8936A0F902E64099E38A2",
            token1
        )
        // Within same 5-minute (300s) window, token stays identical
        assertEquals(token1, token2)
        // Next 5-minute window must produce a different token
        assertTrue(token1 != MicrosoftTtsClient.computeSecMsGecToken(1_700_000_300L))

        val ssml = MicrosoftTtsClient.buildSsml(
            text = "João & Maria <capítulo 1>",
            voiceShortName = "pt-BR-FranciscaNeural",
            speechRate = 1.25f,
            pitch = 1.0f
        )
        assertTrue(ssml.contains("xml:lang='pt-BR'"))
        assertTrue(ssml.contains("<voice name='pt-BR-FranciscaNeural'>"))
        assertTrue(ssml.contains("rate='+25%'"))
        assertTrue(ssml.contains("João &amp; Maria &lt;capítulo 1&gt;"))
    }
}
