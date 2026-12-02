package io.github.loopthread.ferocastclient.viewmodel

import androidx.lifecycle.viewModelScope
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchAndLibraryViewModelTest {
    @Test
    fun whitespaceLibrarySearchIsOmittedAndDuplicateSubmissionIsCoalesced() = runMainTest {
        var loads = 0
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/api/v1/media") {
                loads++
                assertNull(request.url.parameters["search"])
            }
            respond("[]", HttpStatusCode.OK, jsonHeaders)
        }
        val container = testContainer(engine)
        val viewModel = MediaLibraryViewModel(container)
        try {
            runCurrent()
            assertEquals(1, loads)
            viewModel.onSearchChange("   ")
            viewModel.searchNow()
            runCurrent()
            assertEquals(2, loads)
            assertTrue(viewModel.state.value.resultSearch.isEmpty())
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun duplicateDeleteIssuesOnlyOneRequestAndFailureIsOperationSpecific() = runMainTest {
        val deleteGate = CompletableDeferred<Unit>()
        var deletes = 0
        val engine = MockEngine { request ->
            if (request.method.value == "DELETE") {
                deletes++
                deleteGate.await()
                respond("""{"error":"busy"}""", HttpStatusCode.Conflict, jsonHeaders)
            } else {
                respond("[]", HttpStatusCode.OK, jsonHeaders)
            }
        }
        val container = testContainer(engine)
        val viewModel = MediaLibraryViewModel(container)
        try {
            runCurrent()
            viewModel.delete("media-id")
            viewModel.delete("media-id")
            runCurrent()
            assertEquals(1, deletes)
            deleteGate.complete(Unit)
            runCurrent()
            assertEquals("media-id", viewModel.state.value.deleteErrorId)
            assertEquals("busy", viewModel.state.value.deleteError)
            assertNull(viewModel.state.value.error)
            assertFalse(viewModel.state.value.isMutating)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun librarySortIsAppliedWithoutInventingServerSortValues() = runMainTest {
        val engine = MockEngine {
            respond("""[{"id":"1","title":"Zulu","year":"2020"},{"id":"2","title":"Alpha","year":"2024"}]""", HttpStatusCode.OK, jsonHeaders)
        }
        val container = testContainer(engine)
        val viewModel = MediaLibraryViewModel(container)
        try {
            runCurrent()
            viewModel.onSortChange(MediaLibrarySort.TITLE_DESC)
            assertEquals(listOf("Zulu", "Alpha"), viewModel.state.value.items.map { it.title })
            viewModel.onSortChange(MediaLibrarySort.YEAR_DESC)
            assertEquals(listOf("Alpha", "Zulu"), viewModel.state.value.items.map { it.title })
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    @Test
    fun tmdbQueryEditClearsStaleResultsAndWhitespaceSearchIsNoOp() = runMainTest {
        var searches = 0
        val engine = MockEngine { request ->
            if (request.url.encodedPath.endsWith("/search")) searches++
            respond("""[{"id":1,"title":"Matrix","media_type":"movie"}]""", HttpStatusCode.OK, jsonHeaders)
        }
        val container = testContainer(engine)
        val viewModel = TmdbSearchViewModel(container)
        try {
            viewModel.onQueryChange("  Matrix  ")
            viewModel.search()
            runCurrent()
            assertEquals(1, searches)
            assertEquals(listOf("Matrix"), viewModel.state.value.results.map { it.title })
            viewModel.onQueryChange("Mat")
            assertTrue(viewModel.state.value.results.isEmpty())
            assertNull(viewModel.state.value.error)
            assertFalse(viewModel.state.value.searched)
            viewModel.onQueryChange("   ")
            viewModel.search()
            runCurrent()
            assertEquals(1, searches)
        } finally {
            viewModel.viewModelScope.cancel()
            container.close()
        }
    }

    private companion object {
        val jsonHeaders = headersOf("Content-Type", "application/json")
    }
}
