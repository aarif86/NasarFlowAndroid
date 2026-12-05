package sg.nasar.flow.data

/** One find/replace correction: when [spoken] appears in a transcript, write [replacement]. */
data class DictionaryEntry(val spoken: String, val replacement: String)

/**
 * Pure, deterministic find/replace applied to a transcript after decoding. Ported from the iOS
 * `DictionaryMatcher` (single pass, longest spoken form wins, whole word, case-insensitive,
 * whitespace-flexible; output is exactly the replacement text). Not yet ported: per-entry
 * options, multiple spoken forms per entry, and Arabic diacritic/alef tolerance.
 *
 * It only ever applies what the user wrote. Callers keep the raw transcript so it stays
 * retrievable.
 */
class DictionaryMatcher(entries: List<DictionaryEntry>) {
    private val replacements: Map<String, String>
    private val regex: Regex?

    init {
        val usable = entries
            .map { DictionaryEntry(it.spoken.trim(), it.replacement) }
            .filter { it.spoken.isNotEmpty() && it.replacement.isNotEmpty() }
        val map = LinkedHashMap<String, String>()
        for (e in usable) map.putIfAbsent(normalize(e.spoken), e.replacement)
        replacements = map
        val forms = map.keys.sortedByDescending { it.length }
        regex = if (forms.isEmpty()) null else {
            val body = forms.joinToString("|") { form ->
                form.split(' ').joinToString("\\s+") { Regex.escape(it) }
            }
            // Script-aware word boundaries: letters, digits and combining marks in any script.
            Regex("(?<![\\p{L}\\p{N}\\p{M}])(?:$body)(?![\\p{L}\\p{N}\\p{M}])", RegexOption.IGNORE_CASE)
        }
    }

    fun apply(text: String): String {
        val r = regex ?: return text
        return r.replace(text) { m -> replacements[normalize(m.value)] ?: m.value }
    }

    private fun normalize(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
}
