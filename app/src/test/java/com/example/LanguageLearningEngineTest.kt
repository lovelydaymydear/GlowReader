package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.VocabCardEntity
import com.example.engine.BilingualCyclePattern
import com.example.engine.BilingualPhaseKind
import com.example.engine.LanguageLearningEngine
import com.example.engine.SrsRating
import com.example.engine.VocabStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class LanguageLearningEngineTest {

    @Test
    fun sm2Scheduling_advancesIntervalsAndResetsOnAgain() {
        val now = 1_700_000_000_000L
        var card = VocabCardEntity(
            id = "v1",
            term = "resilient",
            translation = "resiliente",
            dueAtMillis = now,
            createdAtMillis = now
        )

        // First GOOD -> 1 day, REVIEWING
        card = LanguageLearningEngine.applyReview(card, SrsRating.GOOD, now)
        assertEquals(1, card.intervalDays)
        assertEquals(1, card.repetitions)
        assertEquals(VocabStatus.REVIEWING.id, card.status)

        // Second GOOD -> 3 days
        card = LanguageLearningEngine.applyReview(card, SrsRating.GOOD, now)
        assertEquals(3, card.intervalDays)
        assertEquals(2, card.repetitions)

        // EASY increases ease factor and jumps ahead
        val easeBefore = card.easeFactor
        card = LanguageLearningEngine.applyReview(card, SrsRating.EASY, now)
        assertTrue(card.easeFactor > easeBefore)
        assertTrue(card.intervalDays > 3)

        // AGAIN resets repetitions and schedules 10-minute retry
        val againRes = LanguageLearningEngine.computeNextReview(card, SrsRating.AGAIN, now)
        assertEquals(0, againRes.nextRepetitions)
        assertEquals(VocabStatus.LEARNING, againRes.nextStatus)
        assertEquals(now + 10L * 60_000L, againRes.nextDueAtMillis)
    }

    @Test
    fun bilingualCycleExpansion_honorsPatternsRepeatsAndMissingTranslation() {
        val oto = LanguageLearningEngine.expandBilingualCycleSteps(
            BilingualCyclePattern.ORIG_TRANS_ORIG,
            sentenceRepeatCount = 1,
            hasTranslation = true
        )
        assertEquals(
            listOf(BilingualPhaseKind.ORIGINAL, BilingualPhaseKind.TRANSLATION, BilingualPhaseKind.ORIGINAL),
            oto.map { it.phase }
        )

        val slowNormal = LanguageLearningEngine.expandBilingualCycleSteps(
            BilingualCyclePattern.ORIG_SLOW_NORMAL,
            sentenceRepeatCount = 2,
            hasTranslation = true
        )
        assertEquals(4, slowNormal.size)
        assertEquals(0.8f, slowNormal[0].speedFactor)
        assertEquals(1.0f, slowNormal[1].speedFactor)

        val noTrans = LanguageLearningEngine.expandBilingualCycleSteps(
            BilingualCyclePattern.TRANS_ORIG,
            sentenceRepeatCount = 3,
            hasTranslation = false
        )
        assertEquals(3, noTrans.size)
        assertTrue(noTrans.all { it.phase == BilingualPhaseKind.ORIGINAL })
    }

    @Test
    fun exportAndTextHelpers_formatCorrectly() {
        val cards = listOf(
            VocabCardEntity(
                id = "v1",
                term = "turn down",
                translation = "recusar, diminuir",
                contextSentence = "She had to turn down the offer.\nNext line.",
                grammarNote = "Phrasal verb",
                sourceBookTitle = "Sample Book"
            )
        )
        val tsv = LanguageLearningEngine.exportCardsToAnkiTsv(cards)
        assertTrue(tsv.contains("#separator:tab"))
        assertTrue(tsv.contains("turn down\trecusar, diminuir\tShe had to turn down the offer. Next line.\tPhrasal verb\tSample Book"))

        val csv = LanguageLearningEngine.exportCardsToCsv(cards)
        assertTrue(csv.contains("\"recusar, diminuir\""))

        val text = "Look at the cat. A caterpillar is not a cat! My cat slept."
        assertEquals(3, LanguageLearningEngine.countOccurrencesInText(text, "cat"))

        val sentence = LanguageLearningEngine.extractSentenceAroundRange(text, text.indexOf("caterpillar"))
        assertEquals("A caterpillar is not a cat!", sentence)
    }

    @Test
    fun readerPreferencesStore_persistsLanguageLearningSettings() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ReaderPreferencesStore(context)

        store.setLanguageHideTranslationUntilTap(true)
        store.setLanguageShadowingPauseMs(2500)
        store.setLanguageOriginalSpeechRateMul(0.8f)
        store.setLanguageTranslationSpeechRateMul(1.15f)
        store.setLanguageBilingualCyclePattern(BilingualCyclePattern.ORIG_TRANS_ORIG.id)
        store.setLanguageSentenceRepeatCount(3)
        store.setLanguageHighlightSavedWords(false)

        val prefs = store.preferences.first()
        assertTrue(prefs.languageHideTranslationUntilTap)
        assertEquals(2500, prefs.languageShadowingPauseMs)
        assertEquals(0.8f, prefs.languageOriginalSpeechRateMul, 0.01f)
        assertEquals(1.15f, prefs.languageTranslationSpeechRateMul, 0.01f)
        assertEquals("ORIG_TRANS_ORIG", prefs.languageBilingualCyclePattern)
        assertEquals(3, prefs.languageSentenceRepeatCount)
        assertEquals(false, prefs.languageHighlightSavedWords)
    }
}
