package sg.nasar.flow.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [pcm16ToFloat32] - no Android framework or instrumentation dependency,
 * so these run under plain `./gradlew test` with no emulator/device. This is the one part of
 * [AudioRecorder] that's meaningful to test this way: the actual `AudioRecord` capture loop
 * genuinely needs a real device/emulator microphone and isn't exercised here (see this project's
 * summary of what is/isn't covered by tests).
 */
class AudioRecorderConversionTest {

    @Test
    fun zeroConvertsToZero() {
        val result = pcm16ToFloat32(shortArrayOf(0))
        assertEquals(0f, result[0], 0f)
    }

    @Test
    fun minShortConvertsToExactlyNegativeOne() {
        // The whole reason this project divides by 32768.0f instead of 32767.0f (see
        // pcm16ToFloat32's doc comment for the two real whisper.cpp references checked before
        // picking this): Short.MIN_VALUE / 32768f is exactly -1.0f, needing no clamping.
        val result = pcm16ToFloat32(shortArrayOf(Short.MIN_VALUE))
        assertEquals(-1.0f, result[0], 0f)
    }

    @Test
    fun maxShortConvertsToJustUnderOne() {
        val result = pcm16ToFloat32(shortArrayOf(Short.MAX_VALUE))
        assertEquals(32767f / 32768f, result[0], 0f)
        assertTrue(result[0] < 1.0f)
    }

    @Test
    fun everyConvertedSampleStaysInWhisperCppsExpectedRange() {
        val samples = shortArrayOf(Short.MIN_VALUE, -1, 0, 1, Short.MAX_VALUE, 16384, -16384)
        val result = pcm16ToFloat32(samples)
        for (value in result) {
            assertTrue("$value out of whisper.cpp's expected [-1, 1] range", value in -1f..1f)
        }
    }

    @Test
    fun onlyConvertsUpToTheGivenLengthNotTheWholeBackingArray() {
        // AudioRecorder reuses one ShortArray across reads and only the first `read` samples of
        // the latest read are valid - pcm16ToFloat32's `length` parameter exists so leftover data
        // from a previous, longer read never leaks into the result.
        val backingArray = shortArrayOf(1000, 2000, 3000)
        val result = pcm16ToFloat32(backingArray, length = 1)
        assertEquals(1, result.size)
        assertEquals(1000f / 32768f, result[0], 0f)
    }
}
