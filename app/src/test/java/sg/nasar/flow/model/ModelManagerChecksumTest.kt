package sg.nasar.flow.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

/**
 * Pure JVM unit tests for [ModelManager]'s checksum verification logic - no Android framework or
 * instrumentation dependency, no network access, and no real 190MB model file (see this project's
 * summary of what is/isn't covered by tests: the actual HTTPS download itself needs a real or
 * mocked server and isn't exercised here).
 *
 * Uses the two most widely-published SHA-256 test vectors (the empty string and "abc", both from
 * NIST's own FIPS 180-4 examples - independently re-verified with a real `sha256sum` while writing
 * this, not taken on faith) rather than inventing ad-hoc expected hashes, so a real mistake in the
 * hashing logic - not just "some hash came out" - would actually be caught.
 */
class ModelManagerChecksumTest {

    @Test
    fun sha256OfEmptyInputMatchesTheWellKnownConstant() {
        val hash = ModelManager.sha256Hex(ByteArrayInputStream(ByteArray(0)))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hash)
    }

    @Test
    fun sha256OfAbcMatchesTheWellKnownNistTestVector() {
        val hash = ModelManager.sha256Hex(
            ByteArrayInputStream("abc".toByteArray(StandardCharsets.US_ASCII))
        )
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hash)
    }

    @Test
    fun hexOutputIsLowercase() {
        val hash = ModelManager.sha256Hex(
            ByteArrayInputStream("Nasar Flow".toByteArray(StandardCharsets.UTF_8))
        )
        assertEquals(hash, hash.lowercase())
    }

    @Test
    fun differentInputsProduceDifferentHashes() {
        val a = ModelManager.sha256Hex(ByteArrayInputStream("a".toByteArray()))
        val b = ModelManager.sha256Hex(ByteArrayInputStream("b".toByteArray()))
        assertNotEquals(a, b)
    }

    @Test
    fun hashIsAlways64LowercaseHexCharactersEvenForInputLargerThanTheTransferBuffer() {
        // Bigger than ModelManager's internal 64KB read buffer, so this also exercises the
        // multi-chunk MessageDigest.update() loop, not just a single-pass hash.
        val bytes = ByteArray(200_000) { (it % 256).toByte() }
        val hash = ModelManager.sha256Hex(ByteArrayInputStream(bytes))
        assertEquals(64, hash.length)
        assertTrue(hash.all { it in "0123456789abcdef" })
    }
}
