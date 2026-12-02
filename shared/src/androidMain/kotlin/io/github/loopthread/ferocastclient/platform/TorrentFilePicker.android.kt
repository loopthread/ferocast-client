package io.github.loopthread.ferocastclient.platform

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import io.github.loopthread.ferocastclient.ui.shared.TorrentFileSelection
import io.github.loopthread.ferocastclient.ui.shared.TorrentMetadataInput
import io.github.loopthread.ferocastclient.ui.shared.TorrentUploadFilePicker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberTorrentUploadFilePicker(): TorrentUploadFilePicker? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pending = remember { mutableStateOf<CompletableDeferred<TorrentFileSelection?>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val result = pending.value
        pending.value = null
        if (uri == null) {
            result?.complete(null)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val selection = withContext(Dispatchers.IO) {
                runCatching {
                    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                        ?: "upload.torrent"
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8 * 1024)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            require(total <= 16 * 1024 * 1024) { "Torrent file is too large" }
                            output.write(buffer, 0, read)
                        }
                        output.toByteArray()
                    } ?: error("Could not read the selected file")
                    TorrentFileSelection(name, bytes)
                }.getOrNull()
            }
            result?.complete(selection)
        }
    }
    DisposableEffect(launcher) {
        onDispose { pending.value?.complete(null); pending.value = null }
    }
    return remember(launcher, context) {
        { _: TorrentMetadataInput ->
            val result = CompletableDeferred<TorrentFileSelection?>()
            pending.value = result
            runCatching { launcher.launch(arrayOf("application/x-bittorrent", "application/octet-stream")) }
                .onFailure { pending.value = null; result.complete(null) }
            result.await()
        }
    }
}
