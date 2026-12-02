package io.github.loopthread.ferocastclient.platform

import androidx.compose.runtime.Composable
import io.github.loopthread.ferocastclient.ui.shared.TorrentMetadataInput
import io.github.loopthread.ferocastclient.ui.shared.TorrentUploadFilePicker

/** Native document picker for .torrent uploads. Null means the platform cannot provide one. */
@Composable
expect fun rememberTorrentUploadFilePicker(): TorrentUploadFilePicker?
