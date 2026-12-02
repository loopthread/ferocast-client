package io.github.loopthread.ferocastclient.platform

/** Returns false when no application/browser can handle the URL. */
expect fun openUrl(url: String): Boolean
