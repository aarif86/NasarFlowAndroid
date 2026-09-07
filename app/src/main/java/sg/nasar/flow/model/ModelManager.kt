package sg.nasar.flow.model

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads, verifies, and locates the single GGML Whisper model this pass ships: the
 * Singlish/English model, the flagship default on iOS too (see the iOS sibling app's
 * `MultilingualWhisper/Utils/Constants.swift`, `.singlish` entries in `modelRemoteURLs` /
 * `modelChecksums`). Scope for this pass is deliberately ONE model, to prove the whisper.cpp
 * pipeline works end to end before juggling more - see
 * [sg.nasar.flow.engine.TranscriptionEngine]'s doc comment for exactly where multi-model
 * auto-routing (already-ported `sg.nasar.flow.routing.LanguageRouter`, which picks between three
 * models) would plug in as explicit future work, and this project's README for the full
 * reasoning.
 *
 * The model file is deliberately never committed to this repo (see `.gitignore`'s `*.bin`
 * rule) and is not platform-specific: the exact bytes the iOS app downloads from the same GitHub
 * Release load unmodified through [sg.nasar.flow.whisper.WhisperBridge.initContext] here too, no
 * conversion needed.
 */
object ModelManager {

    private const val MODEL_FILE_NAME = "ggml-small-singlish.bin"

    private const val MODEL_URL =
        "https://github.com/aarif86/MultilingualWhisper/releases/download/models-v1/ggml-small-singlish.bin"

    // Copied character-for-character from the iOS sibling app's read-only reference copy at
    // MultilingualWhisper/Utils/Constants.swift, modelChecksums[.singlish] - that Swift file
    // remains the source of truth for model provenance; this is a transcription of it, not a
    // second source.
    private const val MODEL_SHA256 = "565bb08506901ac97ca4c491da8c4f95eddb3a1230a5c7f25e44f9361aedf2c8"

    /**
     * Exact size of the real GitHub Release asset - confirmed with a live HEAD request against
     * [MODEL_URL] while building this (`Content-Length: 190085504`), matching the size quoted in
     * both this project's brief and the iOS Constants.swift's `modelApproxSizeBytes[.singlish]`.
     */
    const val MODEL_SIZE_BYTES = 190_085_504L

    private const val TRANSFER_BUFFER_SIZE = 64 * 1024

    /** Where the model lives once downloaded: app-private storage, cleared on uninstall. */
    fun modelFile(context: Context): File = File(context.filesDir, MODEL_FILE_NAME)

    /** Scratch path a download is written to before it's verified and moved into place. */
    private fun tempFile(context: Context): File = File(context.filesDir, "$MODEL_FILE_NAME.part")

    /**
     * True only if [modelFile] exists, is exactly [MODEL_SIZE_BYTES] long, AND hashes to
     * [MODEL_SHA256] - the same three-part check [download] uses to decide whether to skip
     * re-downloading. Hashing 190MB isn't free (roughly a second on a mid-range device) but this
     * is meant to be called once per process - e.g. once by the test screen on launch, and once
     * by `TranscriptionEngine.prepare()`, which then caches the loaded context in memory and
     * never calls this again - not on every keyboard mic tap.
     */
    suspend fun isModelReady(context: Context): Boolean = withContext(Dispatchers.IO) {
        isValid(modelFile(context))
    }

    private fun isValid(file: File): Boolean =
        file.isFile && file.length() == MODEL_SIZE_BYTES && sha256Hex(file) == MODEL_SHA256

    sealed interface DownloadState {
        data class Progress(val bytesDownloaded: Long, val totalBytes: Long) : DownloadState
        data object Verifying : DownloadState
        data object Complete : DownloadState
        data class Failed(val message: String) : DownloadState
    }

    /**
     * Downloads the model into app-private storage, reporting progress as it goes. A cold [Flow]
     * meant for exactly one collector at a time (the test screen's "Download" button); collecting
     * it twice concurrently would race two downloads onto the same temp file.
     *
     * Emits [DownloadState.Complete] immediately, with no network I/O at all, if a valid,
     * fully-verified copy already exists (see [isModelReady]) - this is the "skip re-downloading"
     * behavior.
     *
     * On any failure - network error, a non-2xx response, or a checksum mismatch - the partial
     * file is deleted and [DownloadState.Failed] is emitted so the caller can offer a retry.
     * There is no resume-partial-download support: a reasonable baseline for this pass (every
     * retry starts over from byte zero), not a fully-polished download manager.
     */
    fun download(context: Context): Flow<DownloadState> = flow {
        val destination = modelFile(context)
        if (isValid(destination)) {
            emit(DownloadState.Complete)
            return@flow
        }

        val temp = tempFile(context)
        temp.delete()

        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            // GitHub release assets answer with a 302 to release-assets.githubusercontent.com
            // (confirmed with a real HEAD request while building this) - both hops are HTTPS, and
            // HttpURLConnection follows same-protocol redirects automatically by default. Only a
            // https->http downgrade would need manual handling, which this never does.
            instanceFollowRedirects = true
        }

        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                emit(DownloadState.Failed("Server returned HTTP $responseCode"))
                return@flow
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0 } ?: MODEL_SIZE_BYTES
            val digest = MessageDigest.getInstance("SHA-256")
            var bytesDownloaded = 0L

            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(TRANSFER_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        bytesDownloaded += read
                        emit(DownloadState.Progress(bytesDownloaded, totalBytes))
                    }
                }
            }

            emit(DownloadState.Verifying)
            val actualHash = digest.digest().toHex()
            if (actualHash != MODEL_SHA256) {
                temp.delete()
                emit(
                    DownloadState.Failed(
                        "Downloaded file failed checksum verification (got $actualHash, " +
                            "expected $MODEL_SHA256) - likely a corrupted/interrupted transfer, " +
                            "not a bad model; please retry"
                    )
                )
                return@flow
            }

            if (!temp.renameTo(destination)) {
                temp.delete()
                emit(DownloadState.Failed("Downloaded and verified the model but could not save it to app storage"))
                return@flow
            }

            emit(DownloadState.Complete)
        } catch (e: CancellationException) {
            temp.delete()
            throw e
        } catch (e: IOException) {
            temp.delete()
            emit(DownloadState.Failed(e.message ?: "Download failed"))
        } finally {
            connection.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    // --- Pure, JVM-testable helpers (see ModelManagerChecksumTest) ------------------------------

    internal fun sha256Hex(file: File): String = file.inputStream().use { sha256Hex(it) }

    internal fun sha256Hex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(TRANSFER_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().toHex()
    }

    internal fun ByteArray.toHex(): String {
        val hexChars = "0123456789abcdef"
        val out = StringBuilder(size * 2)
        for (byte in this) {
            val i = byte.toInt() and 0xFF
            out.append(hexChars[i shr 4]).append(hexChars[i and 0x0F])
        }
        return out.toString()
    }
}
