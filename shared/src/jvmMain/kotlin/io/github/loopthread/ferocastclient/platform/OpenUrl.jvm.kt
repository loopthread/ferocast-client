package io.github.loopthread.ferocastclient.platform

import java.awt.Desktop
import java.net.URI

actual fun openUrl(url: String): Boolean = runCatching {
    if (Desktop.isDesktopSupported()) {
        Desktop.getDesktop().browse(URI(url))
        true
    } else {
        false
    }
}.getOrDefault(false)
