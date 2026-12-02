package io.github.loopthread.ferocastclient.data.updater

import platform.Foundation.NSBundle

// iOS has no in-app auto-update; releases are installed manually.
actual fun currentAppVersion(): String =
    NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0.0.0"

actual fun hashFileSha256(path: String): String = error("iOS updates are not supported in-app")

actual suspend fun installUpdate(update: UpdateInfo, assetMatcher: ((String) -> Boolean)?) = Unit
