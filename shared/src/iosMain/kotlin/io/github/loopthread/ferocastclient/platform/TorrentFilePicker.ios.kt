@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package io.github.loopthread.ferocastclient.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.loopthread.ferocastclient.ui.shared.TorrentFileSelection
import io.github.loopthread.ferocastclient.ui.shared.TorrentMetadataInput
import io.github.loopthread.ferocastclient.ui.shared.TorrentUploadFilePicker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.plus
import kotlinx.cinterop.pointed
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerMode
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.darwin.NSObject

val LocalIosDocumentPickerHost = compositionLocalOf<UIViewController?> { null }

private class TorrentPickerDelegate(
    private val onPicked: (NSURL?) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        onPicked(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        onPicked(null)
    }
}

@Composable
actual fun rememberTorrentUploadFilePicker(): TorrentUploadFilePicker? {
    val host = LocalIosDocumentPickerHost.current
    var pending by remember { mutableStateOf(CompletableDeferred<TorrentFileSelection?>()) }
    val delegate = remember { TorrentPickerDelegate { url -> completeTorrentSelection(url, pending) } }
    DisposableEffect(Unit) {
        onDispose { pending.complete(null) }
    }
    return remember(host, delegate) {
        { _: TorrentMetadataInput ->
            val currentHost = host
            if (currentHost == null) {
                null
            } else {
                pending = CompletableDeferred()
                val picker = UIDocumentPickerViewController(
                    documentTypes = listOf("public.data"),
                    inMode = UIDocumentPickerMode.UIDocumentPickerModeOpen,
                ).apply { this.delegate = delegate }
                currentHost.presentViewController(picker, animated = true, completion = null)
                pending.await()
            }
        }
    }
}

private fun completeTorrentSelection(url: NSURL?, pending: CompletableDeferred<TorrentFileSelection?>) {
    if (url == null) {
        pending.complete(null)
        return
    }
    val scoped = url.startAccessingSecurityScopedResource()
    val selection = runCatching {
        val path = url.path ?: error("Selected file has no path")
        val data = NSFileManager.defaultManager.contentsAtPath(path) ?: error("Could not read selected file")
        require(data.length <= 16UL * 1024UL * 1024UL) { "Torrent file is too large" }
        val bytes = data.bytes?.reinterpret<ByteVar>() ?: error("Selected file is empty")
        TorrentFileSelection(
            fileName = url.lastPathComponent ?: "upload.torrent",
            fileBytes = ByteArray(data.length.toInt()) { index -> (bytes + index)!!.pointed.value },
        )
    }.getOrNull()
    if (scoped) url.stopAccessingSecurityScopedResource()
    pending.complete(selection)
}
