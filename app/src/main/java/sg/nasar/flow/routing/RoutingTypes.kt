package sg.nasar.flow.routing

/**
 * The GGML models a clip can be routed to.
 *
 * Trimmed port of the iOS app's `WhisperModelType` (`Models/LanguageTypes.swift`):
 * only the identifiers [LanguageRouter] needs to name a routing decision are
 * here. Everything else that type carries on iOS - local file names, remote
 * URLs, checksums, whisper.cpp language hints - is about downloading/loading a
 * model, not deciding which one to use, and is deliberately not ported yet.
 * GGML model files are out of scope for this pass; see the `whisper` module.
 */
enum class WhisperModelType {
    SINGLISH,
    MALAY,
    ARABIC,
    ENGLISH,
    MULTILINGUAL,
}

/**
 * Language tag for a piece of transcribed text - a *label*, distinct from
 * [WhisperModelType] (which model produced the text). For example, Malay
 * embedded in otherwise Singlish speech stays on the SINGLISH model but is
 * still tagged MALAY or MIXED; only dominant, unmixed Malay actually routes to
 * the dedicated MALAY model. See [LanguageRouter].
 *
 * Faithful port of the iOS app's `LanguageType` (`Models/LanguageTypes.swift`).
 */
enum class LanguageType {
    SINGLISH,
    MALAY,
    ARABIC,
    ENGLISH,
    MIXED,
    UNKNOWN,
}

/**
 * Result of classifying a piece of already-transcribed text.
 *
 * Faithful port of the iOS app's `LanguageClassification`
 * (`Services/LanguageClassifier.swift`).
 */
data class LanguageClassification(
    val recommendedModel: WhisperModelType,
    val languageTag: LanguageType,
    /** 0f..1f. Deliberately coarse - this is a heuristic, not a calibrated probability. */
    val confidence: Float,
    /**
     * Which specific languages were actually detected, in a fixed display order
     * (Arabic, Malay, Singlish, English) - e.g. `[ARABIC, MALAY, SINGLISH]` for
     * "Bismillah, let's go makan lah". Empty only when [languageTag] is UNKNOWN.
     */
    val components: List<LanguageType>,
)
