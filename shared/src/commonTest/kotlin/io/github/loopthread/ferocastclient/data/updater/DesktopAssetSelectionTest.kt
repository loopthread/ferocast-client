package io.github.loopthread.ferocastclient.data.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopAssetSelectionTest {
    @Test
    fun selectsNativeMacosArchitecture() {
        val assets = listOf(
            asset("ferocast-client-0.1.0-macos-x64.dmg"),
            asset("ferocast-client-0.1.0-macos-arm64.dmg"),
        )

        assertEquals(
            assets[1],
            selectDesktopAsset(assets, "Mac OS X", "aarch64"),
        )
        assertEquals(
            assets[0],
            selectDesktopAsset(assets, "Mac OS X", "x86_64"),
        )
    }

    @Test
    fun selectsWindowsAndLinuxInstallers() {
        val assets = listOf(
            asset("ferocast-client-0.1.0-windows-x64.msi"),
            asset("ferocast-client-0.1.0-linux-x64.deb"),
            asset("ferocast-client-0.1.0-linux-arm64.deb"),
        )

        assertEquals(assets[0], selectDesktopAsset(assets, "Windows 11", "amd64"))
        assertEquals(assets[1], selectDesktopAsset(assets, "Linux", "amd64"))
        assertEquals(assets[2], selectDesktopAsset(assets, "Linux", "aarch64"))
    }

    @Test
    fun selectsUniversalMacosAssetOnBothArchitectures() {
        val universal = asset("ferocast-client-0.1.0-macos-universal.dmg")

        assertEquals(universal, selectDesktopAsset(listOf(universal), "Mac OS X", "aarch64"))
        assertEquals(universal, selectDesktopAsset(listOf(universal), "Mac OS X", "x86_64"))
    }

    @Test
    fun fallsBackToArchitectureNeutralAssetButNotWrongArchitecture() {
        val neutral = asset("ferocast-client-0.1.0.dmg")
        val wrong = asset("ferocast-client-0.1.0-macos-x64.dmg")

        assertEquals(neutral, selectDesktopAsset(listOf(wrong, neutral), "Mac OS X", "aarch64"))
        assertNull(selectDesktopAsset(listOf(wrong), "Mac OS X", "aarch64"))
    }

    private fun asset(name: String) = UpdateAsset(name = name, size = 1, url = "https://updates.test/$name")
}
