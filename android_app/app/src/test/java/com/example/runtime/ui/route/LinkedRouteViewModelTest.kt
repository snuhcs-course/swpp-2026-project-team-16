package com.example.runtime.ui.route

import com.example.runtime.data.remote.ApiResponse
import com.example.runtime.data.remote.GeoJsonLineString
import com.example.runtime.data.remote.RouteLinkData
import com.example.runtime.data.remote.SaveRouteRequest
import com.example.runtime.data.remote.SaveRouteResponse
import com.example.runtime.data.repository.RouteRepository
import com.example.runtime.testing.FakeApiService
import com.example.runtime.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class LinkedRouteViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = LinkApi()
    private val viewModel = LinkedRouteViewModel(RouteRepository(api))

    @Test
    fun opensTheLinkedRoute() {
        viewModel.open("abc")

        assertEquals(LinkedRouteState.Loaded("abc", ROUTE), viewModel.state)
        assertEquals(listOf("abc"), api.tokens)
    }

    @Test
    fun aFailedLinkCanBeRetried() {
        api.fail = true
        viewModel.open("abc")
        assertTrue(viewModel.state is LinkedRouteState.Failed)

        api.fail = false
        viewModel.retry()
        assertTrue(viewModel.state is LinkedRouteState.Loaded)
    }

    @Test
    fun savesTheLinkedRouteById() {
        viewModel.open("abc")

        viewModel.save()
        viewModel.save()

        assertEquals(SaveState.Saved, viewModel.saveState)
        assertEquals(listOf(SaveRouteRequest(routeId = 12)), api.saves)
    }

    @Test
    fun resetForgetsTheRoute() {
        viewModel.open("abc")
        viewModel.save()

        viewModel.reset()

        assertNull(viewModel.state)
        assertEquals(SaveState.Idle, viewModel.saveState)
    }

    private class LinkApi : FakeApiService() {
        var fail = false
        val tokens = mutableListOf<String>()
        val saves = mutableListOf<SaveRouteRequest>()

        override suspend fun routeLink(token: String): ApiResponse<RouteLinkData> {
            tokens += token
            if (fail) throw IOException("offline")
            return ApiResponse(status = "success", data = ROUTE)
        }

        override suspend fun saveRoute(body: SaveRouteRequest): SaveRouteResponse {
            saves += body
            return SaveRouteResponse(status = "success", routeId = body.routeId)
        }
    }

    private companion object {
        val ROUTE = RouteLinkData(
            token = "abc",
            routeId = 12,
            title = "Palace loop",
            distance = 3200,
            route = listOf(GeoJsonLineString(coordinates = listOf(listOf(126.97, 37.57), listOf(126.98, 37.575)))),
        )
    }
}
