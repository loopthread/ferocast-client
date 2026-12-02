package io.github.loopthread.ferocastclient.data.updater

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class JvmDownloadTest {
    @Test
    fun computesSha256ForDownloadedFile() {
        val file = File.createTempFile("ferocast-hash-test-", ".bin")
        try {
            file.writeText("abc")
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                hashFileSha256(file.path),
            )
        } finally {
            file.delete()
        }
    }
}
