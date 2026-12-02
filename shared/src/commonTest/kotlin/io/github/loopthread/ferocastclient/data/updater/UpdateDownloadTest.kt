package io.github.loopthread.ferocastclient.data.updater

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class UpdateDownloadTest {
    @Test
    fun streamsSuccessfulResponseWithoutBufferingWholeAsset() = runTest {
        val payload = "update-package".encodeToByteArray()
        val client = client(HttpStatusCode.OK, payload)
        val output = mutableListOf<Byte>()

        val downloaded = streamDownload("https://updates.test/app.apk", payload.size.toLong(), client) { bytes, count ->
            repeat(count) { output += bytes[it] }
        }

        assertEquals(payload.size.toLong(), downloaded)
        assertEquals(payload.decodeToString(), output.toByteArray().decodeToString())
        client.close()
    }

    @Test
    fun rejectsHttpErrors() = runTest {
        val client = client(HttpStatusCode.NotFound, "missing".encodeToByteArray())

        assertFailsWith<UpdateDownloadException> {
            streamDownload("https://updates.test/missing.apk", 0, client) { _, _ -> }
        }
        client.close()
    }

    @Test
    fun rejectsSizeMismatch() = runTest {
        val client = client(HttpStatusCode.OK, "short".encodeToByteArray())

        assertFailsWith<UpdateDownloadException> {
            streamDownload("https://updates.test/app.apk", 100, client) { _, _ -> }
        }
        client.close()
    }

    @Test
    fun acceptsMatchingSha256AndSize() {
        val asset = asset(digest = "sha256:${"a".repeat(64)}", size = 4)

        verifyDownloadedAsset(asset, actualSize = 4, actualSha256 = "A".repeat(64))
    }

    @Test
    fun rejectsChecksumMismatch() {
        val asset = asset(digest = "sha256:${"a".repeat(64)}", size = 4)

        assertFailsWith<UpdateDownloadException> {
            verifyDownloadedAsset(asset, actualSize = 4, actualSha256 = "b".repeat(64))
        }
    }

    @Test
    fun rejectsSizeMismatchDuringVerification() {
        val asset = asset(size = 5)

        assertFailsWith<UpdateDownloadException> {
            verifyDownloadedAsset(asset, actualSize = 4, actualSha256 = "a".repeat(64))
        }
    }

    @Test
    fun rejectsUnsupportedOrMalformedDigests() {
        assertFailsWith<UpdateDownloadException> { expectedSha256(asset(digest = "sha512:abcd")) }
        assertFailsWith<UpdateDownloadException> { expectedSha256(asset(digest = "sha256:not-a-hash")) }
        assertNull(expectedSha256(asset(digest = null)))
    }

    private fun client(status: HttpStatusCode, payload: ByteArray): HttpClient = HttpClient(
        MockEngine {
            respond(
                content = payload,
                status = status,
                headers = headersOf(HttpHeaders.ContentType, "application/octet-stream"),
            )
        },
    )

    private fun asset(digest: String? = null, size: Long = 0) = UpdateAsset(
        name = "app.apk",
        size = size,
        url = "https://updates.test/app.apk",
        digest = digest,
    )
}
