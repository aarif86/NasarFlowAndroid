package sg.nasar.flow.routing

/**
 * Keyword lists used by [LanguageRouter] to classify already-transcribed text.
 *
 * Ported verbatim from the iOS app's `Constants.swift` ("Language detection
 * heuristics" section - `MultilingualWhisper/Utils/Constants.swift`). v1
 * language routing there is rule-based (Arabic Unicode block detection +
 * keyword matching), not a trained classifier - keep this file in sync with
 * that one if the iOS keyword lists ever change.
 */
object RoutingKeywords {

    /**
     * Arabic-script religious/greeting phrases. [LanguageRouter] matches these
     * as substrings of the raw (untokenized) transcript rather than against
     * tokenized words, since some entries here are multi-word phrases (e.g.
     * "ان شاء الله") that would never appear as a single word-token.
     */
    val arabicKeywords: Set<String> = setOf(
        "بسم", "الله", "الرحمن", "الرحيم", "الحمد", "سبحان", "السلام", "عليكم",
        "ماشاء", "استغفر", "الحمدلله", "ان شاء الله", "جزاك",
    )

    /**
     * Whisper's Singlish model is hinted to decode in Latin script, so a spoken
     * Arabic/Islamic phrase like "Bismillah" comes back as the Latin
     * transliteration "Bismillah", not Arabic script. Script-range detection
     * alone would never catch that - these are the common transliterated forms
     * so it still gets recognized as Arabic-influenced. Matched as whole words.
     *
     * "alhamdulillah" is listed twice in the source `Set` literal this was
     * ported from - harmless (a `Set` dedupes it) and kept as-is for a literal,
     * faithful port rather than a "cleaned up" one.
     */
    val romanizedArabicMarkers: Set<String> = setOf(
        "bismillah", "alhamdulillah", "alhamdulillah", "insyaallah", "inshallah",
        "inshaallah", "mashallah", "masyaallah", "subhanallah", "astaghfirullah",
        "jazakallah", "wallahi", "wallah", "assalamualaikum", "salam", "walaikumsalam",
        "akhi", "ukhti", "ameen", "amin",
    )

    /** Matched as whole words. */
    val malayKeywords: Set<String> = setOf(
        "makan", "minum", "jalan", "kampung", "balik", "pergi", "datang",
        "sudah", "belum", "tolong", "terima", "kasih", "selamat", "boleh",
        "tak", "nak", "mau", "rumah",
    )

    /** Matched as whole words. */
    val singlishMarkers: Set<String> = setOf(
        "lah", "leh", "lor", "sia", "wor", "meh", "already", "can", "cannot",
        "shiok", "alamak", "walao", "aiyo", "steady", "sian",
    )
}
