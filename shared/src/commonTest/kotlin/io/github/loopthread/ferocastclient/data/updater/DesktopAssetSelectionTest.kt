package io.github.loopthread.ferocastclient.data.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopAssetSelectionTest {
    private val version = ReleaseVersion(0, 1, 0)

    @Test
    fun selectsExactContractNamesPerOsAndArchitecture() {
        val windows = asset("ferocast-client-0.1.0-windows-amd64.msi")
        val mac = asset("ferocast-client-0.1.0-macos-arm64.dmg")
        val linux = asset("ferocast-client-0.1.0-linux-x86_64.AppImage")
        val assets = listOf(windows, mac, linux)

        assertEquals(windows, selectDesktopAsset(assets, version, "Windows 11", "amd64"))
        assertEquals(mac, selectDesktopAsset(assets, version, "Mac OS X", "aarch64"))
        assertEquals(linux, selectDesktopAsset(assets, version, "Linux", "x86_64"))
    }

    @Test
    fun refusesUnpublishedArchitecturesAndLegacyNames() {
        val legacyMac = asset("ferocast-client-0.1.0-macos-x64.dmg")
        val legacyLinux = asset("ferocast-client-0.1.0-linux-x64.deb")
        val wrongVersion = asset("ferocast-client-0.2.0-windows-amd64.msi")
        val assets = listOf(legacyMac, legacyLinux, wrongVersion)

        // No macOS x64 DMG or Linux arm64 AppImage is published (§8).
        assertNull(selectDesktopAsset(assets, version, "Mac OS X", "x86_64"))
        assertNull(selectDesktopAsset(assets, version, "Linux", "aarch64"))
        assertNull(selectDesktopAsset(assets, version, "Windows 11", "amd64"))
    }

    @Test
    fun refusesUnknownOperatingSystemOrArchitecture() {
        val assets = listOf(asset("ferocast-client-0.1.0-windows-amd64.msi"))

        assertNull(selectDesktopAsset(assets, version, "FreeBSD", "amd64"))
        assertNull(selectDesktopAsset(assets, version, "Linux", "riscv64"))
    }

    private fun asset(name: String) = UpdateAsset(name = name, size = 1, url = "https://updates.test/$name")
}
