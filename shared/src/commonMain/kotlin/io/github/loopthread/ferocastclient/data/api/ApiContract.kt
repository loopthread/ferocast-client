package io.github.loopthread.ferocastclient.data.api

/**
 * The server API version this client was built and tested against.
 *
 * Keep [SUPPORTED_MAJOR] in sync with `info.version` in `contract/openapi.json`;
 * `ApiContractTest` fails when they diverge.
 */
object ApiContract {
    const val SUPPORTED_MAJOR = 1

    fun majorOf(version: String): Int? =
        version.substringBefore('.').trim().toIntOrNull()

    /**
     * Missing version means an older server; keep those working.
     * Present but different (or unparseable) major means hard incompatibility.
     */
    fun isCompatible(serverApiVersion: String): Boolean {
        if (serverApiVersion.isBlank()) return true
        return majorOf(serverApiVersion) == SUPPORTED_MAJOR
    }

    fun mismatchMessage(serverApiVersion: String): String =
        "This server speaks API $serverApiVersion, but this app supports API " +
            "$SUPPORTED_MAJOR.x. Update the app or the server."
}
