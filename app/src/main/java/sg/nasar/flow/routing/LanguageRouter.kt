package sg.nasar.flow.routing

/**
 * v1 language router: Arabic-script detection + curated keyword lists.
 *
 * Faithful logic port of the iOS app's `RuleBasedLanguageClassifier`
 * (`Services/LanguageClassifier.swift`). It classifies a fast *draft
 * transcription* of a whole clip, not raw audio - keyword and script matching
 * need text, and there is no text until something has already transcribed the
 * audio.
 *
 * On iOS, `WhisperService.transcribeWithAutoRouting` uses this classifier for
 * two-pass routing: transcribe once with a default model, classify the
 * resulting text with [classify], and only re-transcribe with a different
 * model if the classifier is confident it picked wrong. That two-pass
 * orchestration - and the ~30s-chunk decode/stitch loop underneath each pass -
 * depends on a live whisper.cpp engine and real GGML model files, so it is
 * NOT ported here. This object only reproduces the whole-clip, text-in/
 * decision-out classification step itself; wiring it up to an actual decoder
 * is future work once the `whisper` module exists.
 */
object LanguageRouter {

    /**
     * Classifies already-transcribed text and recommends which model a clip
     * should be (re-)decoded with. See the object doc for scope.
     */
    fun classify(text: String): LanguageClassification {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return LanguageClassification(
                recommendedModel = WhisperModelType.SINGLISH,
                languageTag = LanguageType.UNKNOWN,
                confidence = 0f,
                components = emptyList(),
            )
        }

        val codePoints = codePointsOf(trimmed)
        val arabicScalarCount = codePoints.count { isArabicCodePoint(it) }
        val arabicRatio = arabicScalarCount.toFloat() / maxOf(codePoints.size, 1).toFloat()

        val words = wordsOf(trimmed)
        val malayHits = words.intersect(RoutingKeywords.malayKeywords).size
        val singlishHits = words.intersect(RoutingKeywords.singlishMarkers).size
        // Arabic keyword phrases are matched against the raw trimmed string, not
        // the word-token set - see RoutingKeywords.arabicKeywords for why.
        val arabicPhraseHits = RoutingKeywords.arabicKeywords.count { trimmed.contains(it) }
        val romanizedArabicHits = words.intersect(RoutingKeywords.romanizedArabicMarkers).size
        val hasArabic = arabicScalarCount > 0 || arabicPhraseHits > 0 || romanizedArabicHits > 0

        val components = mutableListOf<LanguageType>()
        if (hasArabic) components.add(LanguageType.ARABIC)
        if (malayHits > 0) components.add(LanguageType.MALAY)
        if (singlishHits > 0) components.add(LanguageType.SINGLISH)
        if (components.isEmpty()) components.add(LanguageType.ENGLISH)

        // Audio that's dominantly Arabic script: route to the Arabic model outright.
        if (arabicRatio > 0.4f) {
            return LanguageClassification(
                recommendedModel = WhisperModelType.ARABIC,
                languageTag = LanguageType.ARABIC,
                confidence = minOf(1f, 0.55f + arabicRatio),
                components = components,
            )
        }

        // A short Arabic phrase embedded in otherwise Latin-script text
        // ("Bismillah, let's go makan lah") - keep the Singlish model, which
        // handles embedded Arabic loanwords fine, and tag the result Mixed.
        // Covers both actual Arabic script and its common Latin
        // transliterations, since a model hinted to decode in Latin script
        // will render "Bismillah" as exactly that, not as بسم الله.
        if (hasArabic) {
            val tag = if (malayHits > 0 || singlishHits > 0) LanguageType.MIXED else LanguageType.ARABIC
            return LanguageClassification(
                recommendedModel = WhisperModelType.SINGLISH,
                languageTag = tag,
                confidence = 0.55f,
                components = components,
            )
        }

        if (malayHits > 0 && singlishHits > 0) {
            return LanguageClassification(
                recommendedModel = WhisperModelType.SINGLISH,
                languageTag = LanguageType.MIXED,
                confidence = minOf(1f, 0.4f + (malayHits + singlishHits) * 0.1f),
                components = components,
            )
        }

        // Malay markers with no Singlish particles alongside them: dominant/pure
        // Malay, not code-switching - route to the dedicated Malay model instead
        // of leaving it on Singlish (which only needs to handle *embedded* Malay
        // loanwords, the case above where singlishHits > 0 too). Same
        // conservative confidence formula as the Arabic-dominant branch above -
        // a single loanword-level hit won't trigger a full re-decode on its own.
        if (malayHits > 0) {
            return LanguageClassification(
                recommendedModel = WhisperModelType.MALAY,
                languageTag = LanguageType.MALAY,
                confidence = minOf(1f, 0.4f + malayHits * 0.15f),
                components = components,
            )
        }

        if (singlishHits > 0) {
            return LanguageClassification(
                recommendedModel = WhisperModelType.SINGLISH,
                languageTag = LanguageType.SINGLISH,
                confidence = minOf(1f, 0.4f + singlishHits * 0.15f),
                components = components,
            )
        }

        return LanguageClassification(
            recommendedModel = WhisperModelType.SINGLISH,
            languageTag = LanguageType.ENGLISH,
            confidence = 0.3f,
            components = components,
        )
    }

    /** Arabic + Arabic Presentation Forms A/B Unicode blocks. */
    private fun isArabicCodePoint(codePoint: Int): Boolean = when (codePoint) {
        in 0x0600..0x06FF, in 0x0750..0x077F, in 0xFB50..0xFDFF, in 0xFE70..0xFEFF -> true
        else -> false
    }

    /**
     * Every Unicode code point in [text], in order - the Kotlin/JVM equivalent
     * of Swift's `String.unicodeScalars`. Iterating `Char` (UTF-16 code units)
     * directly would over-count any character outside the Basic Multilingual
     * Plane, throwing off the Arabic-ratio math below.
     */
    private fun codePointsOf(text: String): List<Int> {
        val points = mutableListOf<Int>()
        var i = 0
        while (i < text.length) {
            val codePoint = text.codePointAt(i)
            points.add(codePoint)
            i += Character.charCount(codePoint)
        }
        return points
    }

    /**
     * Lowercased, letter-run tokens of [text] - the Kotlin equivalent of
     * Swift's `text.lowercased().split(whereSeparator: { !$0.isLetter })`: any
     * run of non-letter characters (spaces, punctuation, digits, ...) is a
     * separator, and empty pieces are dropped.
     */
    private fun wordsOf(text: String): Set<String> =
        text.lowercase()
            .split(Regex("""[^\p{L}]+"""))
            .filter { it.isNotEmpty() }
            .toSet()
}
