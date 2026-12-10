# Keeping the Ferocast client in sync with the server API contract

Handoff notes for an agent working in `loopthread/ferocast-client`.

## Goal

The server now publishes and enforces an OpenAPI contract. The client must:

1. Refuse to talk to a server whose **API major version** it does not support.
2. Keep its hand-written Ktor client and `kotlinx.serialization` models honest
   against the server's `openapi.json`.
3. Detect contract drift in client CI before it ships.

The client should stay compatible with older servers that predate
`api_version`, but must never silently talk to a future incompatible API.

## Server-side facts

- Server repo: `https://github.com/loopthread/ferocast`
- Contract file: `openapi.json` at the repo root.
- Contract version: `info.version = 1.0.0`.
- URL prefix: `/api/v1`.
- The API version is independent of the server app version. A server `0.2.x`
  release can still ship API `1.x`.
- `GET /health` returns:

  ```json
  {
    "status": "ok",
    "name": "ferocast",
    "api_version": "1.0.0"
  }
  ```

- `GET /echo` also includes `api_version` for diagnostics.
- The live spec is served at `GET /api-docs/openapi.json`.
- Swagger UI is at `/swagger-ui`.
- Server CI:
  - regenerates the spec with `cargo run --bin dump-openapi`;
  - fails if `openapi.json` is stale;
  - fails a PR that introduces breaking contract changes unless the API major
    version is bumped or the PR carries the `api-breaking` label.
- `main` requires the `openapi` check before merging.

Useful raw URLs:

- Spec on `main`:
  `https://raw.githubusercontent.com/loopthread/ferocast/main/openapi.json`
- Spec at a tag:
  `https://raw.githubusercontent.com/loopthread/ferocast/<tag>/openapi.json`

Pin to a tag once a release contains `openapi.json`. Until then, pin a commit
that contains it, for example the current `main` commit `7547996`, rather than
`main`.

## Current client layout

Relevant files:

| File | Purpose |
| --- | --- |
| `shared/src/commonMain/kotlin/io/github/loopthread/ferocastclient/data/api/FerocastApi.kt` | Hand-written Ktor client |
| `shared/src/commonMain/kotlin/io/github/loopthread/ferocastclient/data/model/Models.kt` | Hand-written DTOs |
| `shared/src/commonMain/kotlin/io/github/loopthread/ferocastclient/data/api/AppContainer.kt` | Server URL + token state |
| `shared/src/commonMain/kotlin/io/github/loopthread/ferocastclient/viewmodel/LoginViewModel.kt` | Login/signup/session restore |
| `shared/src/commonTest/.../data/api/FerocastApiTest.kt` | Ktor `MockEngine` tests |
| `.github/workflows/ci.yml` | `:shared:jvmTest` on JDK 21 |

Current stack: Kotlin 2.4.21, Ktor 3.6.2, kotlinx.serialization 1.13.0,
Gradle 9.9.3, JDK 21.

Two important details:

- `FerocastApi` already configures `ignoreUnknownKeys = true`, so additive
  server changes are safe.
- `FerocastApi.health()` already exists but is currently unused. It is the
  natural place to start.

Current model:

```kotlin
@Serializable
data class Health(
    val status: String = "",
    val name: String = "",
)
```

## Phase 1 — runtime API version handshake (do this first)

### 1. Add the field

In `Models.kt`:

```kotlin
@Serializable
data class Health(
    val status: String = "",
    val name: String = "",
    @SerialName("api_version") val apiVersion: String = "",
)
```

### 2. Add a small compatibility helper

Create `data/api/ApiContract.kt`:

```kotlin
package io.github.loopthread.ferocastclient.data.api

object ApiContract {
    /** API major this client was built and tested against. */
    const val SUPPORTED_MAJOR = 1

    fun majorOf(version: String): Int? =
        version.substringBefore('.').trim().toIntOrNull()

    /**
     * Missing version means an older server; keep those working.
     * Present but different major means hard incompatibility.
     */
    fun isCompatible(serverApiVersion: String): Boolean {
        if (serverApiVersion.isBlank()) return true
        return majorOf(serverApiVersion) == SUPPORTED_MAJOR
    }

    fun mismatchMessage(serverApiVersion: String): String =
        "This server speaks API $serverApiVersion, but this app supports API " +
            "$SUPPORTED_MAJOR.x. Update the app or the server."
}
```

### 3. Check before login, signup, and session restore

In `LoginViewModel`:

- In `authenticate(...)`, after `container.serverUrl = server` and before the
  auth request, call `api.health()`.
- If `isCompatible(health.apiVersion)` is false, fail with
  `ApiContract.mismatchMessage(...)` and do **not** send credentials.
- If `health()` fails because the server is unreachable, keep the existing
  “Couldn’t sign in” error.
- In `restoreSession()`, do the same check before `api.me()` so an upgraded
  server doesn’t fail later with a confusing deserialization error.
- Consider caching the last compatibility result per server URL in
  `AppContainer` so switching windows/relaunching doesn’t add a request every
  time. A simple `MutableMap<String, String>` of server URL → API version is
  enough.

Add `MockEngine` tests for:

- `api_version = "1.4.0"` → compatible.
- `api_version = "2.0.0"` → incompatible, no login request sent.
- `api_version` missing → compatible (legacy server).
- `/health` request failing → normal connection error.

### 4. Surface the version in diagnostics

At minimum, include the server API version in the login error. Optionally show
it in the admin/settings screen so support reports are clear.

## Phase 2 — pin the server contract in the client repo

Add:

```text
contract/openapi.json
contract/SOURCE.md
scripts/update-contract.sh
```

`contract/SOURCE.md` should record:

```md
Source: https://github.com/loopthread/ferocast
Pinned ref: 7547996
API version: 1.0.0
Updated: 2026-12-04
```

`scripts/update-contract.sh`:

```bash
#!/usr/bin/env bash
set -euo pipefail
ref="${1:?usage: update-contract.sh <tag-or-commit>}"
curl -fsSL \
  "https://raw.githubusercontent.com/loopthread/ferocast/${ref}/openapi.json" \
  -o contract/openapi.json
printf 'Source: https://github.com/loopthread/ferocast\nPinned ref: %s\n' "$ref" \
  > contract/SOURCE.md
```

Run:

```bash
./scripts/update-contract.sh 7547996
```

Once a release tag contains `openapi.json`, switch to the tag, e.g.
`./scripts/update-contract.sh vX.Y.Z`.

## Phase 3 — contract checks in client CI

Two levels are possible. Start with route coverage, then move to generated
models if the effort is justified.

### Level A (recommended first): route coverage test

Add a JVM test that:

1. Loads `contract/openapi.json` with `kotlinx.serialization.json`.
2. Builds the set of `(method, path)` pairs from the spec.
3. Exercises every `FerocastApi` method against a `MockEngine` that records the
   outgoing request.
4. Asserts every recorded `(method, path)` exists in the spec.

This catches removed/renamed endpoints and is cheap to maintain. The existing
`FerocastApiTest` already uses `MockEngine`, so the infrastructure exists.

Sketch:

```kotlin
val spec = Json.parseToJsonElement(
    File("../contract/openapi.json").readText()
).jsonObject
val paths = spec["paths"]!!.jsonObject

val recorded = mutableListOf<Pair<String, String>>()
val engine = MockEngine { request ->
    recorded += request.method.value to request.url.encodedPath
    respond("{}", HttpStatusCode.OK)
}
// call every FerocastApi method with the mock client, then:
recorded.forEach { (method, path) ->
    assertTrue(
        paths[path]?.jsonObject?.containsKey(method.lowercase()) == true,
        "Client calls $method $path but it is not in openapi.json"
    )
}
```

Path templates such as `/api/v1/torrents/{hash}` must be normalized from the
concrete path (`/api/v1/torrents/abc`) before the lookup.

### Level B: generate a Kotlin KMP client from the spec

Use `openapi-generator` (Gradle plugin) with the `kotlin` generator and
`library=multiplatform`. Generate into a separate Gradle module, e.g.
`contract-client`, and compile it in CI. This proves the spec is consumable and
gives the client a generated source of truth.

Recommended migration:

1. Add the generated module and compile it in CI.
2. Move request/response DTOs to generated models, or generate a typed API
   layer and keep `FerocastApi` as a thin platform-aware wrapper.
3. Delete hand-written DTOs once the generated models are used everywhere.

Do not generate directly into the hand-written `shared` source set until the
generated package layout and `kotlinx.serialization` behavior have been
reviewed.

### CI job

Add a job to `.github/workflows/ci.yml` alongside `test`:

```yaml
  contract:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v6

      - uses: actions/setup-java@v5
        with:
          distribution: zulu
          java-version: '21'

      - uses: gradle/actions/setup-gradle@v6

      - uses: android-actions/setup-android@v4
        with:
          packages: 'platform-tools'

      - name: Run contract tests
        run: ./gradlew :shared:jvmTest --tests '*Contract*'
```

If you add a generated module:

```yaml
      - name: Generate and compile the contract client
        run: ./gradlew :contract-client:compileKotlin
```

Make `contract` a required status check once it is stable.

## Optional: cross-repo automation

Manual updates are fine at first. To automate:

1. On a server release, publish `openapi.json` as a release asset (optional;
   the committed file at the tag already works).
2. In the client, add a scheduled workflow (weekly) and a `workflow_dispatch`:
   - fetch the latest stable server tag via the GitHub API;
   - if it differs from `contract/SOURCE.md`, run
     `scripts/update-contract.sh <tag>`;
   - open a PR with the updated contract and any generated-code changes.
3. Alternative: have the server release send a `repository_dispatch` to the
   client. This needs a GitHub App or fine-grained token with
   `contents: write` and `pull_requests: write` on the client. Store it as a
   secret in the server repo.

Keep the contract update PR reviewable: the JSON diff is the API review.

## Compatibility policy

- Client supports **API major 1**.
- Server may ship API `1.x` with any app version.
- Additive changes (new optional fields, new endpoints) are expected and safe;
  `ignoreUnknownKeys = true` covers new response fields.
- A breaking contract change requires a server major bump and a new `/api/v2`
  prefix. The client must then either add v2 support or refuse with a clear
  message.
- Treat a missing `api_version` as legacy/unknown, not incompatible.

## Acceptance checklist

- [ ] `Health` decodes `api_version`.
- [ ] Login/signup/session restore reject a known-incompatible API major before
      sending credentials.
- [ ] Missing `api_version` still works.
- [ ] `MockEngine` tests cover compatible, incompatible, and legacy responses.
- [ ] `contract/openapi.json` is vendored and its source ref is recorded.
- [ ] Client CI has a `contract` job (route coverage or generated client).
- [ ] `./gradlew :shared:jvmTest` passes.
- [ ] `contract` is a required status check once stable.
- [ ] The client README or AGENTS.md explains how to update the pinned spec.

## Commands

```bash
# Client tests
./gradlew :shared:jvmTest

# Update the pinned server contract
./scripts/update-contract.sh 7547996

# Inspect the server contract locally
curl -fsSL https://raw.githubusercontent.com/loopthread/ferocast/main/openapi.json | jq '.info.version'
```
