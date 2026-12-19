package io.github.loopthread.ferocastclient.data.updater

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class UpdateCheckerTest {
    @Test
    fun reportsNewerReleaseAsAvailableWithDownloadUrlAndDigest() = runTest {
        val checker = checker(RELEASES)

        val result = checker.check(parseReleaseVersion("0.1.0")!!)

        assertIs<UpdateCheckResult.Available>(result)
        assertEquals(ReleaseVersion(0, 2, 0), result.update.version)
        assertEquals("Release notes", result.update.notes)
        val asset = result.update.assets.single()
        assertEquals("app.apk", asset.name)
        assertEquals("https://github.com/o/test-app/releases/download/v0.2.0/app.apk", asset.url)
        // Size and checksum come from manifest.json, not the GitHub asset entry.
        assertEquals(42L, asset.size)
        assertEquals("sha256:${"b".repeat(64)}", asset.digest)
    }

    @Test
    fun reportsUpToDateWhenCurrentIsNewerOrEqual() = runTest {
        val checker = checker(RELEASES)

        assertIs<UpdateCheckResult.UpToDate>(checker.check(parseReleaseVersion("0.3.0")!!))
        assertIs<UpdateCheckResult.UpToDate>(checker.check(parseReleaseVersion("0.2.0")!!))
    }

    @Test
    fun skipsDraftsAndPrereleases() = runTest {
        val checker = checker(RELEASES)

        // 0.3.0 is a draft and 0.2.1 is a prerelease; the latest stable is 0.2.0.
        val result = checker.check(parseReleaseVersion("0.1.0")!!)
        assertIs<UpdateCheckResult.Available>(result)
        assertEquals(ReleaseVersion(0, 2, 0), result.update.version)
    }

    @Test
    fun selectsLatestBuildOnTheSameLine() = runTest {
        val releases = """
            [
              { "tag_name": "v0.1.0", "draft": false, "prerelease": false, "body": "old build", "assets": [] },
              {
                "tag_name": "v0.1.1", "draft": false, "prerelease": false, "body": "new build",
                "assets": [
                  { "name": "app.apk", "size": 7, "browser_download_url": "https://github.com/o/test-app/releases/download/v0.1.1/app.apk" },
                  { "name": "manifest.json", "size": 10, "browser_download_url": "https://github.com/o/test-app/releases/download/v0.1.1/manifest.json" }
                ]
              }
            ]
        """.trimIndent()
        val checker = checker(releases)

        val result = checker.check(parseReleaseVersion("0.1.0")!!)

        assertIs<UpdateCheckResult.Available>(result)
        assertEquals("0.1.1", result.update.version.toString())
        assertEquals("new build", result.update.notes)
    }

    @Test
    fun failsWhenLatestReleaseHasNoManifest() = runTest {
        val releases = """
            [
              {
                "tag_name": "v0.2.0", "draft": false, "prerelease": false, "body": "notes",
                "assets": [
                  { "name": "app.apk", "size": 42, "browser_download_url": "https://github.com/o/test-app/releases/download/v0.2.0/app.apk" }
                ]
              }
            ]
        """.trimIndent()

        val result = checker(releases).check(parseReleaseVersion("0.1.0")!!)

        assertIs<UpdateCheckResult.Failed>(result)
        assertTrue(result.message.contains("manifest.json"))
    }

    @Test
    fun offersOnlyManifestListedAssets() = runTest {
        val releases = """
            [
              {
                "tag_name": "v0.2.0", "draft": false, "prerelease": false, "body": "notes",
                "assets": [
                  { "name": "app.apk", "size": 1, "browser_download_url": "https://github.com/o/test-app/releases/download/v0.2.0/app.apk" },
                  { "name": "other.apk", "size": 1, "browser_download_url": "https://github.com/o/test-app/releases/download/v0.2.0/other.apk" },
                  { "name": "manifest.json", "size": 10, "browser_download_url": "https://github.com/o/test-app/releases/download/v0.2.0/manifest.json" }
                ]
              }
            ]
        """.trimIndent()

        val result = checker(releases).check(parseReleaseVersion("0.1.0")!!)

        assertIs<UpdateCheckResult.Available>(result)
        assertEquals(listOf("app.apk"), result.update.assets.map { it.name })
    }

    @Test
    fun reportsFailedForMissingRepository() = runTest {
        val checker = checker(RELEASES, repository = "missing")

        assertIs<UpdateCheckResult.Failed>(checker.check(parseReleaseVersion("0.1.0")!!))
    }

    @Test
    fun reportsFailedWhenGitHubRateLimitsTheCheck() = runTest {
        val checker = UpdateChecker(
            ReleaseApi(baseUrl = "https://api.github.test", httpClient = client(RELEASES, HttpStatusCode.Forbidden)),
            owner = "o",
            repository = "test-app",
        )

        val result = checker.check(parseReleaseVersion("0.1.0")!!)

        assertIs<UpdateCheckResult.Failed>(result)
        assertTrue(result.message.contains("temporarily unavailable"))
    }

    @Test
    fun sendsGitHubApiHeadersAndPagination() = runTest {
        var userAgent: String? = null
        var accept: String? = null
        var perPage: String? = null
        val api = ReleaseApi(
            baseUrl = "https://api.github.test",
            httpClient = HttpClient(
                MockEngine { request ->
                    userAgent = request.headers[HttpHeaders.UserAgent]
                    accept = request.headers[HttpHeaders.Accept]
                    perPage = request.url.parameters["per_page"]
                    respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                },
            ) {
                install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
            },
        )

        assertEquals(emptyList(), api.fetchReleases("o", "test-app"))
        assertEquals("ferocast-client-updater", userAgent)
        assertEquals("application/vnd.github+json", accept)
        assertEquals("100", perPage)
    }

    private fun checker(json: String, repository: String = "test-app") = UpdateChecker(
        ReleaseApi(baseUrl = "https://api.github.test", httpClient = client(json)),
        owner = "o",
        repository = repository,
    )

    private fun client(
        json: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): HttpClient = HttpClient(
        MockEngine { request ->
            val path = request.url.encodedPath
            val missingRepo = path.endsWith("/repos/o/missing/releases")
            when {
                path.contains("/v0.2.0/manifest.json") ->
                    respond(MANIFEST_020, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/octet-stream"))
                path.contains("/v0.1.1/manifest.json") ->
                    respond(MANIFEST_011, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/octet-stream"))
                missingRepo ->
                    respond("""{"message":"Not Found"}""", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                else ->
                    respond(json, status, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        },
    ) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
    }

    private companion object {
        val RELEASES = """
            [
              {
                "tag_name": "v0.3.0",
                "draft": true,
                "prerelease": false,
                "body": "draft",
                "assets": []
              },
              {
                "tag_name": "v0.2.2-rc.1",
                "draft": false,
                "prerelease": false,
                "body": "pre by tag",
                "assets": []
              },
              {
                "tag_name": "v0.2.1",
                "draft": false,
                "prerelease": true,
                "body": "pre",
                "assets": []
              },
              {
                "tag_name": "v0.2.0",
                "draft": false,
                "prerelease": false,
                "body": "Release notes",
                "assets": [
                  {
                    "name": "app.apk",
                    "size": 100,
                    "digest": "sha256:${"a".repeat(64)}",
                    "browser_download_url": "https://github.com/o/test-app/releases/download/v0.2.0/app.apk"
                  },
                  {
                    "name": "manifest.json",
                    "size": 10,
                    "browser_download_url": "https://github.com/o/test-app/releases/download/v0.2.0/manifest.json"
                  }
                ]
              },
              { "tag_name": "v0.1.0", "draft": false, "prerelease": false, "body": "old", "assets": [] }
            ]
        """.trimIndent()

        val MANIFEST_020 = """
            {
              "schemaVersion": 1,
              "app": "test-app",
              "version": "0.2.0",
              "channel": "stable",
              "tag": "v0.2.0",
              "commit": "abc123",
              "publishedAt": "2026-01-01T00:00:00Z",
              "assets": [
                { "name": "app.apk", "sha256": "${"b".repeat(64)}", "size": 42 }
              ]
            }
        """.trimIndent()

        val MANIFEST_011 = """
            {
              "schemaVersion": 1,
              "app": "test-app",
              "version": "0.1.1",
              "channel": "stable",
              "tag": "v0.1.1",
              "commit": "abc123",
              "publishedAt": "2026-01-01T00:00:00Z",
              "assets": [
                { "name": "app.apk", "sha256": "${"c".repeat(64)}", "size": 7 }
              ]
            }
        """.trimIndent()
    }
}
