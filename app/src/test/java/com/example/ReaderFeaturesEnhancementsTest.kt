package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.local.AudioNarrationMode
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.OfflineAudioDownloadMode
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.resolveEffectiveTranslationDisplayMode
import com.example.engine.AudioPlaybackUiState
import com.example.engine.MsNeuralVoice
import com.example.engine.OfflineNeuralVoiceCatalog
import com.example.engine.ParagraphRepeatEngine
import com.example.engine.ParagraphRepeatState
import com.example.engine.ParagraphRepeatTransition
import com.example.engine.SegmentRange
import com.example.engine.TranslationVoiceResolver
import com.example.engine.interleaveBilingualDownloadEntries
import com.example.ui.buildOfflineAudioStem
import com.example.ui.components.findCorrespondingTranslatedSegment
import com.example.ui.components.resolveFocusLockTextState
import com.example.ui.components.resolveFocusLockWordRanges
import com.example.ui.resolveHighlightedDownloadSnippet
import com.example.ui.screens.resolveTranslatedBlockWordRange
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ReaderFeaturesEnhancementsTest {

    @Test
    fun paragraphRepeatEngine_splitsMultiAndSingleNewlinesCorrectly() {
        val multiText = "First paragraph here.\n\nSecond paragraph here.\n\n\nThird paragraph here."
        val multiSpans = ParagraphRepeatEngine.splitChapterParagraphSpans(multiText)
        assertEquals(3, multiSpans.size)
        assertEquals("First paragraph here.", multiSpans[0].text)
        assertEquals("Second paragraph here.", multiSpans[1].text)
        assertEquals("Third paragraph here.", multiSpans[2].text)

        val singleLineText = "Line one.\nLine two.\nLine three."
        val singleSpans = ParagraphRepeatEngine.splitChapterParagraphSpans(singleLineText)
        assertEquals(3, singleSpans.size)
        assertEquals(listOf("Line one.", "Line two.", "Line three."), singleSpans.map { it.text })
    }

    @Test
    fun paragraphRepeatEngine_findIndicesAndBuildMergedState() {
        val chapterText = "Alpha one.\n\nBravo two.\n\nCharlie three.\n\nDelta four."
        val spans = ParagraphRepeatEngine.splitChapterParagraphSpans(chapterText)
        assertEquals(4, spans.size)

        // Selection spanning end of Bravo into start of Charlie -> indices [1, 2]
        val startOffset = spans[1].startChar + 3
        val endOffset = spans[2].startChar + 4
        val picked = ParagraphRepeatEngine.findParagraphIndicesInRange(spans, startOffset, endOffset)
        assertEquals(listOf(1, 2), picked)

        // Contiguous indices [1, 2] merge into a single continuous char range
        val contiguousState = ParagraphRepeatEngine.buildState(
            bookId = "book1",
            chapterId = "ch1",
            chapterIndex = 0,
            chapterText = chapterText,
            selectedIndices = listOf(2, 1),
            maxPasses = 3,
            isTranslatedText = false
        )
        assertNotNull(contiguousState)
        contiguousState!!
        assertTrue(contiguousState.hasValidSelection)
        assertEquals(listOf(1, 2), contiguousState.selectedParagraphIndices)
        assertEquals(1, contiguousState.charRanges.size)
        assertEquals(spans[1].startChar until spans[2].endChar, contiguousState.charRanges.first())
        assertEquals("§2–3·1/3", contiguousState.compactBadgeLabel())

        // Non-contiguous indices [0, 2] produce two distinct ranges
        val nonContiguous = ParagraphRepeatEngine.buildState(
            bookId = "book1",
            chapterId = "ch1",
            chapterIndex = 0,
            chapterText = chapterText,
            selectedIndices = listOf(0, 2),
            maxPasses = null,
            isTranslatedText = true
        )!!
        assertEquals(2, nonContiguous.charRanges.size)
        assertEquals("2§·∞", nonContiguous.compactBadgeLabel())
    }

    @Test
    fun paragraphRepeatEngine_transitionsRespectFiniteInfiniteAndMismatch() {
        val chapterText = "Para one.\n\nPara two."
        var finite = ParagraphRepeatEngine.buildState(
            bookId = "b1",
            chapterId = "ch_1",
            chapterIndex = 0,
            chapterText = chapterText,
            selectedIndices = listOf(0),
            maxPasses = 2,
            isTranslatedText = false
        )!!

        // Mismatched chapter falls through
        val mismatch = ParagraphRepeatEngine.resolveNextOnPassCompleted(finite, "ch_other")
        assertTrue(mismatch is ParagraphRepeatTransition.FallThroughDefault)

        // Pass 1 finished -> Replay pass 2
        val t1 = ParagraphRepeatEngine.resolveNextOnPassCompleted(finite, "ch_1")
        assertTrue(t1 is ParagraphRepeatTransition.ReplayParagraphs)
        finite = (t1 as ParagraphRepeatTransition.ReplayParagraphs).updatedState
        assertEquals(2, finite.currentPass)

        // Pass 2 finished -> CompletedAllPasses and deactivated
        val t2 = ParagraphRepeatEngine.resolveNextOnPassCompleted(finite, "ch_1")
        assertTrue(t2 is ParagraphRepeatTransition.CompletedAllPasses)
        t2 as ParagraphRepeatTransition.CompletedAllPasses
        assertEquals(2, t2.completedPasses)
        assertFalse(t2.updatedState.isActive)

        // Infinite loop keeps replaying indefinitely
        var infinite = ParagraphRepeatState(
            isActive = true,
            bookId = "b1",
            chapterId = "ch_1",
            chapterIndex = 0,
            selectedParagraphIndices = listOf(1),
            charRanges = listOf(11..19),
            maxPasses = null,
            currentPass = 1
        )
        repeat(4) { i ->
            val next = ParagraphRepeatEngine.resolveNextOnPassCompleted(infinite, "ch_1")
            assertTrue(next is ParagraphRepeatTransition.ReplayParagraphs)
            infinite = (next as ParagraphRepeatTransition.ReplayParagraphs).updatedState
            assertEquals(i + 2, infinite.currentPass)
        }
    }

    @Test
    fun focusLockTextState_resolvesTranslatedBilingualAndFallbackCorrectly() {
        val original = "First English paragraph.\n\nSecond English paragraph.\n\nThird English paragraph."
        val translated = "Primeiro parágrafo em português.\n\nSegundo parágrafo em português.\n\nTerceiro parágrafo em português."
        val chapter = ChapterEntity(
            id = "b1_0",
            bookId = "b1",
            chapterIndex = 0,
            title = "Chapter 1",
            contentText = original,
            translatedText = translated,
            translatedLanguage = "Português"
        )

        // 1. Display mode TRANSLATED -> primary text is translated
        val translatedDisplay = resolveFocusLockTextState(
            chapter = chapter,
            audioState = AudioPlaybackUiState(),
            isThisChapterAudio = false,
            showTranslatedChapter = false,
            translationDisplayMode = TranslationDisplayMode.TRANSLATED,
            audioNarrationMode = AudioNarrationMode.ORIGINAL,
            translationTargetLang = "Português",
            fallbackCharOffset = original.indexOf("Second")
        )
        assertTrue(translatedDisplay.isShowingTranslationAsPrimary)
        assertEquals(translated, translatedDisplay.primaryText)
        assertNull(translatedDisplay.secondaryTranslatedText)
        assertTrue(translatedDisplay.modeBadge?.contains("Tradução") == true)
        assertTrue(translatedDisplay.resolvedFallbackCharOffset > 0)

        // 2. AudioNarrationMode.TRANSLATION -> primary text is translated even in ORIGINAL display mode
        val translatedAudio = resolveFocusLockTextState(
            chapter = chapter,
            audioState = AudioPlaybackUiState(activeChapterId = chapter.id, isPlaying = true),
            isThisChapterAudio = true,
            showTranslatedChapter = false,
            translationDisplayMode = TranslationDisplayMode.ORIGINAL,
            audioNarrationMode = AudioNarrationMode.TRANSLATION,
            translationTargetLang = "Português",
            fallbackCharOffset = 0
        )
        assertTrue(translatedAudio.isShowingTranslationAsPrimary)
        assertEquals(translated, translatedAudio.primaryText)

        // 3. Bilingual mode with active snippet -> original primary + secondary snippet
        val bilingualLive = resolveFocusLockTextState(
            chapter = chapter,
            audioState = AudioPlaybackUiState(
                activeChapterId = chapter.id,
                isPlaying = true,
                activeBilingualPhase = "TRANSLATION",
                activeTranslatedSnippet = "Segundo parágrafo ao vivo"
            ),
            isThisChapterAudio = true,
            showTranslatedChapter = false,
            translationDisplayMode = TranslationDisplayMode.BILINGUAL,
            audioNarrationMode = AudioNarrationMode.BOTH,
            translationTargetLang = "Português",
            fallbackCharOffset = 0
        )
        assertFalse(bilingualLive.isShowingTranslationAsPrimary)
        assertEquals(original, bilingualLive.primaryText)
        assertEquals("Segundo parágrafo ao vivo", bilingualLive.secondaryTranslatedText)
        assertTrue(bilingualLive.modeBadge?.contains("Bilíngue") == true)

        // 4. Bilingual fallback matching corresponding paragraph when activeTranslatedSnippet is null
        val secondOrigOffset = original.indexOf("Second English")
        val matchedPara = findCorrespondingTranslatedSegment(original, translated, secondOrigOffset)
        assertEquals("Segundo parágrafo em português.", matchedPara)

        // 5. Missing translation falls back cleanly to original
        val noTransChapter = chapter.copy(translatedText = null)
        val noTransState = resolveFocusLockTextState(
            chapter = noTransChapter,
            audioState = AudioPlaybackUiState(),
            isThisChapterAudio = false,
            showTranslatedChapter = true,
            translationDisplayMode = TranslationDisplayMode.TRANSLATED,
            audioNarrationMode = AudioNarrationMode.TRANSLATION,
            translationTargetLang = "Português",
            fallbackCharOffset = 0
        )
        assertFalse(noTransState.isShowingTranslationAsPrimary)
        assertEquals(original, noTransState.primaryText)
        assertNull(noTransState.modeBadge)
    }

    @Test
    fun readerPreferencesStore_persistsKeepScreenOnWhileReading() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ReaderPreferencesStore(context)

        val initial = store.preferences.first()
        assertFalse(initial.keepScreenOnWhileReading)

        store.setKeepScreenOnWhileReading(true)
        assertTrue(store.preferences.first().keepScreenOnWhileReading)

        store.setKeepScreenOnWhileReading(false)
        assertFalse(store.preferences.first().keepScreenOnWhileReading)
    }

    @Test
    fun translationVoiceResolver_respectsManualChoiceAndAutoLanguageMatchingForMsVoices() {
        val voices = listOf(
            MsNeuralVoice("en-US-AndrewMultilingualNeural", "Andrew Multilingual", "en-US", "Inglês (EUA)", "Masculino"),
            MsNeuralVoice("en-US-JennyNeural", "Jenny", "en-US", "Inglês (EUA)", "Feminino"),
            MsNeuralVoice("pt-BR-AntonioNeural", "Antonio", "pt-BR", "Português (Brasil)", "Masculino"),
            MsNeuralVoice("es-ES-AlvaroNeural", "Alvaro", "es-ES", "Espanhol (Espanha)", "Masculino")
        )

        // Manual mode keeps chosen voice verbatim even if target language differs
        val manualChosen = TranslationVoiceResolver.resolveMsVoice(
            autoVoice = false,
            manualVoiceShortName = "es-ES-AlvaroNeural",
            fallbackNarrationVoice = "en-US-JennyNeural",
            targetLangLabel = "Português",
            availableVoices = voices,
            textHint = "Este texto está claramente em português para teste."
        )
        assertEquals("es-ES-AlvaroNeural", manualChosen)

        // Manual mode with blank selection falls back to main narration voice
        val manualFallback = TranslationVoiceResolver.resolveMsVoice(
            autoVoice = false,
            manualVoiceShortName = "",
            fallbackNarrationVoice = "en-US-JennyNeural",
            targetLangLabel = "Português",
            availableVoices = voices
        )
        assertEquals("en-US-JennyNeural", manualFallback)

        // Auto mode keeps multilingual fallback voice
        val autoMultilingual = TranslationVoiceResolver.resolveMsVoice(
            autoVoice = true,
            manualVoiceShortName = "es-ES-AlvaroNeural",
            fallbackNarrationVoice = "en-US-AndrewMultilingualNeural",
            targetLangLabel = "Português",
            availableVoices = voices
        )
        assertEquals("en-US-AndrewMultilingualNeural", autoMultilingual)

        // Auto mode picks matching available voice when fallback is single-language and mismatches target
        val autoMatched = TranslationVoiceResolver.resolveMsVoice(
            autoVoice = true,
            manualVoiceShortName = "es-ES-AlvaroNeural",
            fallbackNarrationVoice = "en-US-JennyNeural",
            targetLangLabel = "Português",
            availableVoices = voices
        )
        assertEquals("pt-BR-AntonioNeural", autoMatched)
    }

    @Test
    fun translationVoiceResolver_respectsManualAndAutoForNeuralVoices() {
        val manualId = "paradee:em_alex"
        val fallbackId = "paradee:af_heart"

        val manualResolved = TranslationVoiceResolver.resolveNeuralVoice(
            autoVoice = false,
            manualVoiceId = manualId,
            fallbackNarrationVoiceId = fallbackId,
            targetLangLabel = "Português",
            isVoiceReady = { true }
        )
        assertEquals(manualId, manualResolved)

        val expectedPtReady = OfflineNeuralVoiceCatalog.ALL_VOICES.first {
            it.languageCode.substringBefore('-').equals("pt", ignoreCase = true)
        }.id
        val autoResolvedPt = TranslationVoiceResolver.resolveNeuralVoice(
            autoVoice = true,
            manualVoiceId = manualId,
            fallbackNarrationVoiceId = fallbackId,
            targetLangLabel = "Português",
            isVoiceReady = { id -> id == expectedPtReady }
        )
        assertEquals(expectedPtReady, autoResolvedPt)
    }

    @Test
    fun readerPreferencesStore_persistsTranslationVoicePreferences() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ReaderPreferencesStore(context)

        store.setBilingualAutoVoice(false)
        store.setTranslatedMsVoice("pt-BR-AntonioNeural")
        store.setTranslatedAndroidVoice("pt-br-x-afs-local")
        store.setTranslatedNeuralVoice("paradee:pf_dora")

        val saved = store.preferences.first()
        assertFalse(saved.bilingualAutoVoice)
        assertEquals("pt-BR-AntonioNeural", saved.translatedMsVoiceShortName)
        assertEquals("pt-br-x-afs-local", saved.translatedAndroidVoiceName)
        assertEquals("paradee:pf_dora", saved.translatedNeuralVoiceId)

        store.setBilingualAutoVoice(true)
        assertTrue(store.preferences.first().bilingualAutoVoice)
    }

    @Test
    fun translationVoiceResolver_resolvesMsDialogueVoicesAutoAndManual() {
        val voices = listOf(
            MsNeuralVoice("pt-BR-FranciscaNeural", "Francisca", "pt-BR", "Português (Brasil)", "Feminino"),
            MsNeuralVoice("pt-BR-AntonioNeural", "Antonio", "pt-BR", "Português (Brasil)", "Masculino"),
            MsNeuralVoice("en-US-GuyNeural", "Guy", "en-US", "Inglês (EUA)", "Masculino"),
            MsNeuralVoice("es-ES-ElviraNeural", "Elvira", "es-ES", "Espanhol (Espanha)", "Feminino")
        )

        // When dialogue voice disabled, returns narration voice
        val disabled = TranslationVoiceResolver.resolveMsDialogueVoice(
            autoVoice = true,
            dialogueEnabled = false,
            manualDialogueShortName = "pt-BR-AntonioNeural",
            fallbackDialogueVoice = "en-US-GuyNeural",
            effectiveNarrationVoice = "pt-BR-FranciscaNeural",
            targetLangLabel = "Português",
            availableVoices = voices
        )
        assertEquals("pt-BR-FranciscaNeural", disabled)

        // Manual mode honors chosen dialogue voice verbatim
        val manual = TranslationVoiceResolver.resolveMsDialogueVoice(
            autoVoice = false,
            dialogueEnabled = true,
            manualDialogueShortName = "es-ES-ElviraNeural",
            fallbackDialogueVoice = "en-US-GuyNeural",
            effectiveNarrationVoice = "pt-BR-FranciscaNeural",
            targetLangLabel = "Português",
            availableVoices = voices
        )
        assertEquals("es-ES-ElviraNeural", manual)

        // Auto mode avoids foreign-language fallback and chooses opposite-gender target-language voice
        val autoMatched = TranslationVoiceResolver.resolveMsDialogueVoice(
            autoVoice = true,
            dialogueEnabled = true,
            manualDialogueShortName = "es-ES-ElviraNeural",
            fallbackDialogueVoice = "en-US-GuyNeural",
            effectiveNarrationVoice = "pt-BR-FranciscaNeural",
            targetLangLabel = "Português",
            availableVoices = voices
        )
        assertEquals("pt-BR-AntonioNeural", autoMatched)
    }

    @Test
    fun translationVoiceResolver_resolvesNeuralDialogueVoicesAutoAndManual() {
        val manualDia = "paradee:pm_santa"
        val manualResult = TranslationVoiceResolver.resolveNeuralDialogueVoice(
            autoVoice = false,
            dialogueEnabled = true,
            manualDialogueVoiceId = manualDia,
            fallbackDialogueVoiceId = "paradee:am_adam",
            effectiveNarrationVoiceId = "paradee:pf_dora",
            targetLangLabel = "Português",
            isVoiceReady = { true }
        )
        assertEquals(manualDia, manualResult)

        // Auto mode picks ready Portuguese opposite-gender voice when fallback is English
        val readySet = setOf("paradee:pf_dora", "paradee:pm_alex")
        val autoResult = TranslationVoiceResolver.resolveNeuralDialogueVoice(
            autoVoice = true,
            dialogueEnabled = true,
            manualDialogueVoiceId = manualDia,
            fallbackDialogueVoiceId = "paradee:am_adam",
            effectiveNarrationVoiceId = "paradee:pf_dora",
            targetLangLabel = "Português",
            isVoiceReady = { it in readySet }
        )
        assertEquals("paradee:pm_alex", autoResult)
    }

    @Test
    fun readerPreferencesStore_persistsAndInheritsTranslationDialogueVoicePreferences() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ReaderPreferencesStore(context)

        // Unset translated dialogue enabled inherits global dialogue voice toggle
        store.setTtsDialogueVoiceEnabled(true)
        assertTrue(store.preferences.first().translatedDialogueVoiceEnabled)

        // Explicit translation dialogue preferences persist independently
        store.setTranslatedDialogueVoiceEnabled(false)
        assertFalse(store.preferences.first().translatedDialogueVoiceEnabled)

        store.setTranslatedDialogueVoiceEnabled(true)
        store.setTranslatedMsDialogueVoice("pt-BR-AntonioNeural")
        store.setTranslatedAndroidDialogueVoice("pt-br-x-dia-local")
        store.setTranslatedNeuralDialogueVoice("paradee:pm_alex")

        val saved = store.preferences.first()
        assertTrue(saved.translatedDialogueVoiceEnabled)
        assertEquals("pt-BR-AntonioNeural", saved.translatedMsDialogueVoiceShortName)
        assertEquals("pt-br-x-dia-local", saved.translatedAndroidDialogueVoiceName)
        assertEquals("paradee:pm_alex", saved.translatedNeuralDialogueVoiceId)
    }

    @Test
    fun translationModeSync_mapsModesAndPreventsStaleOriginalOverride() {
        assertEquals(AudioNarrationMode.ORIGINAL, TranslationDisplayMode.ORIGINAL.toNarrationMode())
        assertEquals(AudioNarrationMode.BOTH, TranslationDisplayMode.BILINGUAL.toNarrationMode())
        assertEquals(AudioNarrationMode.TRANSLATION, TranslationDisplayMode.TRANSLATED.toNarrationMode())

        assertEquals(TranslationDisplayMode.ORIGINAL, AudioNarrationMode.ORIGINAL.toDisplayMode())
        assertEquals(TranslationDisplayMode.BILINGUAL, AudioNarrationMode.BOTH.toDisplayMode())
        assertEquals(TranslationDisplayMode.TRANSLATED, AudioNarrationMode.TRANSLATION.toDisplayMode())

        // Stale showTranslatedChapter=true must NOT override explicit ORIGINAL display mode
        assertEquals(
            TranslationDisplayMode.ORIGINAL,
            resolveEffectiveTranslationDisplayMode(TranslationDisplayMode.ORIGINAL, showTranslatedChapter = true)
        )
        assertEquals(
            TranslationDisplayMode.TRANSLATED,
            resolveEffectiveTranslationDisplayMode(TranslationDisplayMode.TRANSLATED, showTranslatedChapter = false)
        )
        assertEquals(
            TranslationDisplayMode.BILINGUAL,
            resolveEffectiveTranslationDisplayMode(TranslationDisplayMode.BILINGUAL, showTranslatedChapter = false)
        )
    }

    @Test
    fun readerPreferencesStore_persistsSyncedTranslationAndNarrationModesAtomically() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ReaderPreferencesStore(context)

        store.setTranslationAndNarrationModes(TranslationDisplayMode.BILINGUAL, AudioNarrationMode.BOTH)
        var prefs = store.preferences.first()
        assertEquals(TranslationDisplayMode.BILINGUAL, prefs.translationDisplayMode)
        assertEquals(AudioNarrationMode.BOTH, prefs.audioNarrationMode)

        store.setTranslationAndNarrationModes(TranslationDisplayMode.TRANSLATED, AudioNarrationMode.TRANSLATION)
        prefs = store.preferences.first()
        assertEquals(TranslationDisplayMode.TRANSLATED, prefs.translationDisplayMode)
        assertEquals(AudioNarrationMode.TRANSLATION, prefs.audioNarrationMode)

        store.setTranslationAndNarrationModes(TranslationDisplayMode.ORIGINAL, AudioNarrationMode.ORIGINAL)
        prefs = store.preferences.first()
        assertEquals(TranslationDisplayMode.ORIGINAL, prefs.translationDisplayMode)
        assertEquals(AudioNarrationMode.ORIGINAL, prefs.audioNarrationMode)
    }

    @Test
    fun focusLockWordRanges_routesPrimaryAndTranslatedWordRangesByPhase() {
        val origPhase = resolveFocusLockWordRanges(
            audioState = AudioPlaybackUiState(
                activeWordRange = 5..10,
                activeTranslatedWordRange = 2..6,
                activeBilingualPhase = "ORIGINAL"
            ),
            isThisChapterAudio = true
        )
        assertFalse(origPhase.isSpeakingTranslatedSnippet)
        assertEquals(5..10, origPhase.primaryWordRange)
        assertNull(origPhase.translatedWordRange)

        val transPhase = resolveFocusLockWordRanges(
            audioState = AudioPlaybackUiState(
                activeWordRange = 5..10,
                activeTranslatedWordRange = 2..6,
                activeBilingualPhase = "TRANSLATION"
            ),
            isThisChapterAudio = true
        )
        assertTrue(transPhase.isSpeakingTranslatedSnippet)
        assertNull(transPhase.primaryWordRange)
        assertEquals(2..6, transPhase.translatedWordRange)

        val otherChapter = resolveFocusLockWordRanges(
            audioState = AudioPlaybackUiState(
                activeWordRange = 5..10,
                activeTranslatedWordRange = 2..6,
                activeBilingualPhase = "TRANSLATION"
            ),
            isThisChapterAudio = false
        )
        assertFalse(otherChapter.isSpeakingTranslatedSnippet)
        assertNull(otherChapter.primaryWordRange)
        assertNull(otherChapter.translatedWordRange)
    }

    @Test
    fun resolveTranslatedBlockWordRange_mapsSnippetOffsetIntoBlock() {
        val block = "Primeiro bloco. Segundo trecho aqui."
        val snippet = "Segundo trecho"
        val range = resolveTranslatedBlockWordRange(
            blockText = block,
            activeSnippet = snippet,
            activeSnippetWordRange = 8..13 // "trecho"
        )
        val anchor = block.indexOf(snippet)
        assertEquals((anchor + 8) until (anchor + 14), range)
        assertEquals("trecho", block.substring(range!!.first, range.last + 1))

        // Out-of-bounds / missing snippet gracefully falls back to direct block range or null
        assertNull(resolveTranslatedBlockWordRange("", snippet, 0..3))
        assertNull(resolveTranslatedBlockWordRange(block, null, 0..3))
    }

    @Test
    fun interleaveBilingualDownloadEntries_handlesEqualAndUnequalCounts() {
        val o0 = SegmentRange(0, 0, 5, "One.")
        val o1 = SegmentRange(1, 6, 11, "Two.")
        val t0 = SegmentRange(0, 0, 4, "Um.")
        val t1 = SegmentRange(1, 5, 10, "Dois.")
        val t2 = SegmentRange(2, 11, 16, "Três.")

        val equal = interleaveBilingualDownloadEntries(listOf(o0, o1), listOf(t0, t1))
        assertEquals(listOf("One.", "Um.", "Two.", "Dois."), equal.map { it.segment.text })
        assertEquals(listOf(false, true, false, true), equal.map { it.isTranslation })

        val unequal = interleaveBilingualDownloadEntries(listOf(o0, o1), listOf(t0, t1, t2))
        assertEquals(5, unequal.size)
        assertFalse(unequal.first().isTranslation)
        assertEquals(listOf("One.", "Two."), unequal.filter { !it.isTranslation }.map { it.segment.text })
        assertEquals(listOf("Um.", "Dois.", "Três."), unequal.filter { it.isTranslation }.map { it.segment.text })
    }

    @Test
    fun buildOfflineAudioStem_andHighlightedSnippetResolution() {
        assertEquals("ch_1", buildOfflineAudioStem("ch_1", OfflineAudioDownloadMode.ORIGINAL, "Português"))
        assertEquals("ch_1_trans_portugu_s", buildOfflineAudioStem("ch_1", OfflineAudioDownloadMode.TRANSLATION, "Português"))
        assertEquals("ch_1_bilingual_english", buildOfflineAudioStem("ch_1", OfflineAudioDownloadMode.BILINGUAL, "English"))
        assertEquals("ch_1_highlight", buildOfflineAudioStem("ch_1", OfflineAudioDownloadMode.HIGHLIGHTED_SNIPPET, "Português"))

        val chapter = ChapterEntity(
            id = "b1_0",
            bookId = "b1",
            chapterIndex = 0,
            title = "Cap 1",
            contentText = "Original first sentence. Original second sentence.",
            translatedText = "Primeira frase traduzida. Segunda frase traduzida."
        )
        val highlight = HighlightEntity(
            id = "h1",
            bookId = "b1",
            bookTitle = "Livro",
            chapterIndex = 0,
            chapterTitle = "Cap 1",
            startOffset = 0,
            endOffset = 14,
            selectedText = "Original first",
            noteText = "",
            colorKey = "amber"
        )
        val repeatState = ParagraphRepeatState(
            isActive = true,
            bookId = "b1",
            chapterId = chapter.id,
            chapterIndex = 0,
            selectedParagraphIndices = listOf(0),
            charRanges = listOf(0..24),
            maxPasses = 2,
            currentPass = 1,
            isTranslatedText = true
        )

        // Priority 1: paragraph repeat selection
        val fromRepeat = resolveHighlightedDownloadSnippet(
            chapter = chapter,
            paragraphRepeatState = repeatState,
            chapterHighlights = listOf(highlight),
            activeAudioSegmentRange = 0..10,
            activeTranslatedSnippet = "Frase ao vivo"
        )
        assertEquals("Primeira frase traduzida." to true, fromRepeat)

        // Priority 2: active translated snippet
        val fromTranslated = resolveHighlightedDownloadSnippet(
            chapter = chapter,
            paragraphRepeatState = null,
            chapterHighlights = listOf(highlight),
            activeAudioSegmentRange = 0..10,
            activeTranslatedSnippet = "Frase ao vivo"
        )
        assertEquals("Frase ao vivo" to true, fromTranslated)

        // Priority 3: active audio segment range
        val fromSegment = resolveHighlightedDownloadSnippet(
            chapter = chapter,
            paragraphRepeatState = null,
            chapterHighlights = listOf(highlight),
            activeAudioSegmentRange = 25..49,
            activeTranslatedSnippet = null
        )
        assertEquals("Original second sentence." to false, fromSegment)

        // Priority 4: saved highlights
        val fromHighlights = resolveHighlightedDownloadSnippet(
            chapter = chapter,
            paragraphRepeatState = null,
            chapterHighlights = listOf(highlight),
            activeAudioSegmentRange = null,
            activeTranslatedSnippet = null
        )
        assertEquals("Original first" to false, fromHighlights)

        // Priority 5: null when nothing is selected/active/highlighted
        assertNull(resolveHighlightedDownloadSnippet(chapter, null, emptyList(), null, null))
    }
}
