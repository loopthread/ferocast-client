package io.github.loopthread.ferocastclient.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.loopthread.ferocastclient.ui.shared.TorrentFileSelection
import io.github.loopthread.ferocastclient.ui.shared.TorrentMetadataInput
import io.github.loopthread.ferocastclient.ui.shared.TorrentUploadFilePicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

@Composable
actual fun rememberTorrentUploadFilePicker(): TorrentUploadFilePicker? = remember {
    { _: TorrentMetadataInput ->
        withContext(Dispatchers.IO) {
            var file: File? = null
            SwingUtilities.invokeAndWait {
                val chooser = JFileChooser().apply {
                    fileFilter = object : javax.swing.filechooser.FileFilter() {
                        override fun accept(file: File): Boolean = file.isDirectory || file.extension.equals("torrent", ignoreCase = true)
                        override fun getDescription(): String = "Torrent files (*.torrent)"
                    }
                    dialogTitle = "Choose a .torrent file"
                    approveButtonText = "Upload"
                }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) file = chooser.selectedFile
            }
            file?.takeIf { it.isFile && it.length() <= 16 * 1024 * 1024 }?.let {
                TorrentFileSelection(it.name, it.readBytes())
            }
        }
    }
}
