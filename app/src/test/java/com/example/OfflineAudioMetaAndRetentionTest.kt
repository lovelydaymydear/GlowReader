package com.example

import com.example.engine.OfflineAudioMeta
import com.example.engine.OfflineAudioMetadataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OfflineAudioMetaAndRetentionTest {

    @Test
    fun encodeAndDecodeJsonRoundTrip() {
        val original = OfflineAudioMeta(
            chapterId = "book1_4",
            audioFilePath = "/data/user/0/app/files/audiobooks/book1_4.wav",
            voiceKey = "NEURAL|kokoro:pf_dora|",
            voiceDisplayName = "Dora (Kokoro \"INT8\")",
            engineLabel = "Kokoro INT8",
            downloadedAtMs = 1_760_000_000_000L,
            sizeBytes = 2_457_600L
        )
        val encoded = OfflineAudioMetadataStore.encodeJson(original)
        val decoded = OfflineAudioMetadataStore.decodeJson(encoded)
        assertNotNull(decoded)
        assertEquals(original, decoded)
    }

    @Test
    fun retentionExpirationRespectsNeverAndDayBoundaries() {
        val dayMs = 24L * 60L * 60L * 1000L
        val now = 1_800_000_000_000L

        assertFalse(OfflineAudioMetadataStore.isExpired(now - 365L * dayMs, retentionDays = 0, nowMs = now))
        assertFalse(OfflineAudioMetadataStore.isExpired(now - 6L * dayMs, retentionDays = 7, nowMs = now))
        assertFalse(OfflineAudioMetadataStore.isExpired(now - 7L * dayMs, retentionDays = 7, nowMs = now))
        assertTrue(OfflineAudioMetadataStore.isExpired(now - 7L * dayMs - 1L, retentionDays = 7, nowMs = now))
        assertTrue(OfflineAudioMetadataStore.isExpired(now - 31L * dayMs, retentionDays = 30, nowMs = now))
        assertFalse(OfflineAudioMetadataStore.isExpired(now - 29L * dayMs, retentionDays = 30, nowMs = now))
        assertFalse(OfflineAudioMetadataStore.isExpired(0L, retentionDays = 7, nowMs = now))
    }

    @Test
    fun voiceMatchAndPlaybackFallbackPreference() {
        val meta = OfflineAudioMeta(
            chapterId = "ch_1",
            audioFilePath = "/tmp/ch_1.wav",
            voiceKey = "ONLINE|pt-BR-FranciscaNeural|",
            voiceDisplayName = "Francisca (pt-BR)",
            engineLabel = "Online (Rust)",
            downloadedAtMs = 1_760_000_000_000L,
            sizeBytes = 100_000L
        )

        assertTrue(OfflineAudioMetadataStore.doesVoiceMatch(meta, "ONLINE|pt-BR-FranciscaNeural|"))
        assertFalse(OfflineAudioMetadataStore.doesVoiceMatch(meta, "NEURAL|kokoro:pf_dora|"))

        // When user prefers live voice on mismatch, different voice should NOT use offline WAV
        assertFalse(
            OfflineAudioMetadataStore.shouldUseOfflineAudio(
                hasValidWav = true,
                meta = meta,
                currentVoiceKey = "NEURAL|kokoro:pf_dora|",
                preferLiveVoiceOnMismatch = true
            )
        )
        // When user disables preferLiveVoiceOnMismatch, play downloaded offline WAV even if voice differs
        assertTrue(
            OfflineAudioMetadataStore.shouldUseOfflineAudio(
                hasValidWav = true,
                meta = meta,
                currentVoiceKey = "NEURAL|kokoro:pf_dora|",
                preferLiveVoiceOnMismatch = false
            )
        )
        // Missing WAV never uses offline mode
        assertFalse(
            OfflineAudioMetadataStore.shouldUseOfflineAudio(
                hasValidWav = false,
                meta = meta,
                currentVoiceKey = "ONLINE|pt-BR-FranciscaNeural|",
                preferLiveVoiceOnMismatch = false
            )
        )
    }

    @Test
    fun parseLegacyVoiceStamps() {
        val neural = OfflineAudioMetadataStore.parseLegacyVoiceStamp("NEURAL|kokoro:pf_dora||BALANCED|DEFAULT|160|INT8")
        assertEquals("NEURAL|kokoro:pf_dora|", neural.first)
        assertTrue(neural.second.contains("Dora", ignoreCase = true))
        assertTrue(neural.third.contains("Kokoro", ignoreCase = true))

        val online = OfflineAudioMetadataStore.parseLegacyVoiceStamp("ONLINE|RUST|pt-BR-AntonioNeural||160")
        assertEquals("ONLINE|pt-BR-AntonioNeural|", online.first)
        assertEquals("Antonio (pt-BR)", online.second)

        val android = OfflineAudioMetadataStore.parseLegacyVoiceStamp("ANDROID|pt-br-x-afs-local|com.google.android.tts|160")
        assertEquals("ANDROID|pt-br-x-afs-local", android.first)
        assertEquals("pt-br-x-afs", android.second)
    }

    @Test
    fun writeReadAndDeleteSidecarsCleanupAllFiles() {
        val dir = Files.createTempDirectory("glowreader_meta_test").toFile()
        try {
            val wav = File(dir, "book_1.wav")
            wav.writeBytes(ByteArray(256))
            OfflineAudioMetadataStore.legacyVoiceFileFor(wav.absolutePath)
                .writeText("ONLINE|RUST|pt-BR-FranciscaNeural||160")

            val meta = OfflineAudioMeta(
                chapterId = "book_1",
                audioFilePath = wav.absolutePath,
                voiceKey = "ONLINE|pt-BR-FranciscaNeural|",
                voiceDisplayName = "Francisca (pt-BR)",
                engineLabel = "Online (Rust)",
                downloadedAtMs = System.currentTimeMillis() - 10_000L,
                sizeBytes = wav.length()
            )
            assertTrue(OfflineAudioMetadataStore.writeMeta(meta))

            val readBack = OfflineAudioMetadataStore.readMeta("book_1", wav.absolutePath)
            assertNotNull(readBack)
            assertEquals("Francisca (pt-BR)", readBack?.voiceDisplayName)
            assertEquals("ONLINE|pt-BR-FranciscaNeural|", readBack?.voiceKey)

            assertTrue(OfflineAudioMetadataStore.computeDirectoryBytes(dir) > 256L)

            val freed = OfflineAudioMetadataStore.deleteAudioAndSidecars(wav.absolutePath)
            assertTrue(freed > 256L)
            assertFalse(wav.exists())
            assertFalse(OfflineAudioMetadataStore.metaFileFor(wav.absolutePath).exists())
            assertFalse(OfflineAudioMetadataStore.legacyVoiceFileFor(wav.absolutePath).exists())
            assertNull(OfflineAudioMetadataStore.readMeta("book_1", wav.absolutePath))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun formattingHelpersProduceCleanLabels() {
        assertEquals("Nunca expira", OfflineAudioMetadataStore.formatRetentionLabel(0))
        assertEquals("7 dias", OfflineAudioMetadataStore.formatRetentionLabel(7))
        assertEquals("512 B", OfflineAudioMetadataStore.formatBytesLabel(512L))
        assertEquals("2 KB", OfflineAudioMetadataStore.formatBytesLabel(2048L))
        assertEquals("1.5 MB", OfflineAudioMetadataStore.formatBytesLabel((1.5 * 1024 * 1024).toLong()))
        assertEquals("Francisca (pt-BR)", OfflineAudioMetadataStore.prettyOnlineVoiceName("pt-BR-FranciscaNeural"))
    }
}
