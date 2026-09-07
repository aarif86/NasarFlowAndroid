package sg.nasar.flow.routing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [LanguageRouter] - no Android framework or
 * instrumentation dependency, so these run under plain `./gradlew test` with
 * no emulator/device.
 *
 * Fixture phrases and expected outcomes are carried over from the iOS app's
 * `LanguageClassifierTests.swift` (`MultilingualWhisperTests/`), which already
 * validated them against the real, shipped classifier - reusing them here
 * (rather than inventing new fixtures) is what makes this a check on the port
 * itself, not just a check that some code runs.
 */
class LanguageRouterTest {

    @Test
    fun blankTextIsUnknownWithZeroConfidenceAndNoComponents() {
        val result = LanguageRouter.classify("   ")

        assertEquals(WhisperModelType.SINGLISH, result.recommendedModel)
        assertEquals(LanguageType.UNKNOWN, result.languageTag)
        assertEquals(0f, result.confidence, 0f)
        assertTrue(result.components.isEmpty())
    }

    @Test
    fun dominantArabicScriptRoutesToArabicModel() {
        val result = LanguageRouter.classify("بسم الله الرحمن الرحيم الحمد لله رب العالمين")

        assertEquals(WhisperModelType.ARABIC, result.recommendedModel)
        assertEquals(LanguageType.ARABIC, result.languageTag)
        assertTrue(result.confidence > 0.6f)
        assertEquals(listOf(LanguageType.ARABIC), result.components)
    }

    @Test
    fun embeddedRomanizedArabicPhraseStaysOnSinglishModelAndTagsMixed() {
        // Whisper's Singlish model is hinted to decode in Latin script, so a
        // spoken "Bismillah" comes back transliterated, not as Arabic script -
        // this is also flow.nasar.sg's landing-page demo phrase (Arabic + Malay
        // + Singlish in one sentence).
        val result = LanguageRouter.classify("Bismillah, let's go makan lah")

        assertEquals(WhisperModelType.SINGLISH, result.recommendedModel)
        assertEquals(LanguageType.MIXED, result.languageTag)
        // The badge should say what's actually being spoken, not a generic
        // "Mixed" label - see LanguageClassification.components.
        assertEquals(listOf(LanguageType.ARABIC, LanguageType.MALAY, LanguageType.SINGLISH), result.components)
    }

    @Test
    fun romanizedArabicPhraseAloneIsTaggedArabic() {
        val result = LanguageRouter.classify("Bismillah, we are ready to begin")

        assertEquals(WhisperModelType.SINGLISH, result.recommendedModel)
        assertEquals(LanguageType.ARABIC, result.languageTag)
    }

    @Test
    fun dominantMalayWithNoSinglishMarkersRoutesToMalayModel() {
        // Pure/dominant Malay (no Singlish particles alongside it) routes to
        // the dedicated Malay model - distinct from the embedded-loanword case
        // below, which stays on Singlish.
        val result = LanguageRouter.classify("Nak pergi makan tak? Jalan sekarang.")

        assertEquals(WhisperModelType.MALAY, result.recommendedModel)
        assertEquals(LanguageType.MALAY, result.languageTag)
        assertEquals(listOf(LanguageType.MALAY), result.components)
    }

    @Test
    fun singlishMarkersAreTaggedSinglish() {
        val result = LanguageRouter.classify("Wah this one very shiok already lah")

        assertEquals(WhisperModelType.SINGLISH, result.recommendedModel)
        assertEquals(LanguageType.SINGLISH, result.languageTag)
    }

    @Test
    fun mixedMalayAndSinglishStaysOnSinglishModel() {
        // Malay *embedded* in Singlish speech (Singlish particles present too)
        // is different from dominant/pure Malay above - the Singlish model
        // already handles embedded Malay loanwords fine, so this must NOT
        // reroute to the dedicated Malay model, which would lose the English/
        // Singlish majority of the clip.
        val result = LanguageRouter.classify("Jalan already lah, tak boleh wait")

        assertEquals(WhisperModelType.SINGLISH, result.recommendedModel)
        assertEquals(LanguageType.MIXED, result.languageTag)
    }

    @Test
    fun flowNasarSgDemoPhraseStaysOnSinglishModel() {
        // Exact demo phrase from flow.nasar.sg's landing page (Singlish + Malay).
        val result = LanguageRouter.classify("Wah shiok sia, we go makan then balik house")

        assertEquals(WhisperModelType.SINGLISH, result.recommendedModel)
        assertEquals(LanguageType.MIXED, result.languageTag)
        assertEquals(listOf(LanguageType.MALAY, LanguageType.SINGLISH), result.components)
    }

    @Test
    fun codeSwitchedNarrationWithTrailingArabicPhraseStaysOnSinglishModel() {
        // Mirrors a real bug report: several clauses of Singlish/Malay
        // narration with just one Arabic/Islamic interjection near the end
        // ("wallah") must not be confidently routed away to the Arabic model -
        // that model can't handle the Singlish/Malay majority of the clip at
        // all, and doing so silently throws away a mostly-good transcript for
        // a much worse one.
        val result = LanguageRouter.classify(
            "My name is Ariff already lah, jalan jalan cari makan sometimes wallah"
        )

        assertEquals(WhisperModelType.SINGLISH, result.recommendedModel)
    }

    @Test
    fun plainEnglishWithNoKeywordMatchesFallsBackToLowConfidenceSinglishRouting() {
        // The ambiguous / no-keyword-match case: no Arabic script, no Arabic
        // phrase, no Malay marker, no Singlish marker. The real iOS fallback is
        // NOT "route to the English model" - it stays on the Singlish model
        // (which handles plain English fine) and is merely *tagged* English,
        // at a low, explicitly-below-0.5 confidence.
        val result = LanguageRouter.classify("The weather today is quite pleasant")

        assertEquals(WhisperModelType.SINGLISH, result.recommendedModel)
        assertEquals(LanguageType.ENGLISH, result.languageTag)
        assertTrue(result.confidence < 0.5f)
    }
}
