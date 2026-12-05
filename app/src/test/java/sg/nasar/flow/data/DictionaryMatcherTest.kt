package sg.nasar.flow.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DictionaryMatcherTest {
    private fun m(vararg p: Pair<String, String>) = DictionaryMatcher(p.map { DictionaryEntry(it.first, it.second) })

    @Test fun replacesWholeWordCaseInsensitive() {
        assertEquals("Meet at Nasar Flow", m("nasar flow" to "Nasar Flow").apply("Meet at nasar flow"))
    }
    @Test fun doesNotMatchInsideWords() {
        assertEquals("catalog cat", m("cat" to "cat").apply("catalog cat"))
        assertEquals("scatter X", m("cat" to "X").apply("scatter cat"))
    }
    @Test fun longestSpokenFormWins() {
        assertEquals("B", m("voice" to "A", "voice ink" to "B").apply("voice ink"))
    }
    @Test fun singlePassDoesNotRematchOutput() {
        assertEquals("b c", m("a" to "b", "b" to "c").apply("a b"))
    }
    @Test fun whitespaceFlexibleAndDialectUntouched() {
        assertEquals("InsyaAllah lah", m("insya allah" to "InsyaAllah").apply("insya   allah lah"))
    }
    @Test fun replacementIsLiteral() {
        assertEquals("cost \$1 \\0", m("price" to "\$1 \\0").let { it.apply("cost price") })
    }
    @Test fun emptyDictionaryIsIdentity() {
        assertEquals("eh bro lah", m().apply("eh bro lah"))
    }
}
