package com.example.runtime.ui.route

import com.example.runtime.R
import com.example.runtime.data.remote.ApiResponse
import com.example.runtime.data.remote.ElevationData
import com.example.runtime.data.remote.ElevationLookupRequest
import com.example.runtime.data.remote.GenerateRouteRequest
import com.example.runtime.data.remote.GeneratedRouteData
import com.example.runtime.data.remote.GeoJsonLineString
import com.example.runtime.data.remote.GeoJsonPoint
import com.example.runtime.data.remote.OpenElevationApiService
import com.example.runtime.data.remote.Place
import com.example.runtime.data.remote.PlaceName
import com.example.runtime.data.remote.RouteBody
import com.example.runtime.data.remote.RouteLinkCreated
import com.example.runtime.data.remote.RouteLinkRequest
import com.example.runtime.data.remote.RouteOption
import com.example.runtime.data.remote.SaveRouteRequest
import com.example.runtime.data.remote.SaveRouteResponse
import com.example.runtime.data.remote.ShareRouteRequest
import com.example.runtime.data.remote.SharedRoute
import com.example.runtime.data.repository.CommunityRepository
import com.example.runtime.data.repository.RouteRepository
import com.example.runtime.testing.FakeApiService
import com.example.runtime.testing.MainDispatcherRule
import com.example.runtime.ui.common.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class RouteViewModelOptionsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = RouteApi()
    private val viewModel by lazy { RouteViewModel(RouteRepository(api), CommunityRepository(api)) }

    @Test
    fun share_sendsTheGeneratedRouteAndRemembersTheSharedId() {
        api.response = generated(option(1, 3010), option(2, 3062))
        generate()
        var sharedId: Int? = null

        viewModel.share("  Morning loop  ", " flat ") { sharedId = it }

        val request = api.shareRequests.single()
        assertEquals(1, request.temporaryRouteId)
        assertNull(request.routeId)
        assertEquals("Morning loop", request.title)
        assertEquals("flat", request.description)
        assertEquals(41, sharedId)
        assertEquals(41, viewModel.sharedRouteId)
        assertEquals(ShareState.Idle, viewModel.shareState)

        viewModel.selectOption(1)
        assertNull(viewModel.sharedRouteId)
    }

    @Test
    fun share_usesTheSavedRouteIdWhenAlreadySaved() {
        api.response = generated(option(1, 3010))
        api.savedRouteId = 9
        generate()
        viewModel.save()

        viewModel.share("Loop", "") {}

        val request = api.shareRequests.single()
        assertEquals(9, request.routeId)
        assertNull(request.temporaryRouteId)
    }

    @Test
    fun shareLink_makesOneLinkPerRouteAndReusesIt() {
        api.response = generated(option(1, 3010), option(2, 3062))
        generate()
        val urls = mutableListOf<String>()

        viewModel.shareLink(onReady = { urls += it }, onFailed = {})
        viewModel.shareLink(onReady = { urls += it }, onFailed = {})

        assertEquals(listOf(RouteLinkRequest(temporaryRouteId = 1)), api.linkRequests)
        assertEquals(2, urls.size)
        assertTrue(urls.all { it.endsWith("/r/token-1") })
        assertFalse(viewModel.isCreatingLink)

        viewModel.selectOption(1)
        viewModel.shareLink(onReady = { urls += it }, onFailed = {})
        assertEquals(RouteLinkRequest(temporaryRouteId = 2), api.linkRequests.last())
    }

    @Test
    fun shareLink_usesTheSavedRouteBecauseSavingRemovesTheGeneratedOne() {
        api.response = generated(option(1, 3010))
        api.savedRouteId = 9
        generate()
        viewModel.save()

        viewModel.shareLink(onReady = {}, onFailed = {})

        assertEquals(RouteLinkRequest(routeId = 9), api.linkRequests.single())
    }

    @Test
    fun shareLink_reportsAFailureAndCanBeRetried() {
        api.response = generated(option(1, 3010))
        api.failLink = true
        generate()
        var failure: UiText? = null
        var url: String? = null

        viewModel.shareLink(onReady = { url = it }, onFailed = { failure = it })
        assertTrue(failure != null)
        assertNull(url)

        api.failLink = false
        viewModel.shareLink(onReady = { url = it }, onFailed = {})
        assertTrue(url!!.endsWith("/r/token-1"))
    }

    @Test
    fun share_ignoresBlankTitlesAndRepeatShares() {
        api.response = generated(option(1, 3010))
        generate()

        viewModel.share("   ", "") {}
        assertTrue(api.shareRequests.isEmpty())

        viewModel.share("Loop", "") {}
        viewModel.share("Loop", "") {}
        assertEquals(1, api.shareRequests.size)
    }

    @Test
    fun share_failureCanBeRetried() {
        api.response = generated(option(1, 3010))
        generate()
        api.failShare = true

        viewModel.share("Loop", "") {}
        assertEquals(ShareState.Failed(UiText.Resource(R.string.error_network)), viewModel.shareState)
        assertNull(viewModel.sharedRouteId)

        viewModel.clearShareError()
        assertEquals(ShareState.Idle, viewModel.shareState)
        api.failShare = false
        viewModel.share("Loop", "") {}
        assertEquals(42, viewModel.sharedRouteId)
    }

    @Test
    fun generate_showsAllOptionsAndSelectsTheFirst() {
        api.response = generated(option(1, 3010), option(2, 3062), option(3, 2600))

        assertTrue(generate())

        assertEquals(listOf(1, 2, 3), viewModel.options.map { it.temporaryRouteId })
        assertEquals(0, viewModel.selectedOption)
        assertEquals(1, viewModel.generated?.temporaryRouteId)
        assertEquals(3000, api.requests.single().distance)
    }

    @Test
    fun languageChange_showsSelectedPlacesInTheNewLanguage() {
        viewModel.selectPlace(viewModel.startField, coex)

        viewModel.onLanguageChange("ko")
        assertEquals("코엑스", viewModel.startField.input)
        assertEquals("서울 강남구 영동대로 513", viewModel.startField.selected?.address)
        assertTrue(api.translateRequests.isEmpty())

        viewModel.onLanguageChange("en")
        assertEquals(listOf(Triple("코엑스", "서울 강남구 영동대로 513", "en")), api.translateRequests)
        assertEquals("COEX Mall", viewModel.startField.input)
        assertEquals("513 Yeongdong-daero, Gangnam-gu, Seoul", viewModel.startField.selected?.address)
        assertEquals("코엑스", viewModel.startField.selected?.nameKo)
    }

    @Test
    fun languageChange_keepsPlacesWithoutAKoreanName() {
        viewModel.selectPoint(viewModel.startField, "Map point", 126.952, 37.46)
        api.failReverse = true

        viewModel.onLanguageChange("ko")

        assertEquals("Map point", viewModel.startField.input)
        assertTrue(api.translateRequests.isEmpty())
    }

    @Test
    fun languageChange_keepsTheNameWhenTranslationFails() {
        viewModel.selectPlace(viewModel.startField, coex)
        viewModel.onLanguageChange("ko")
        api.failTranslate = true

        viewModel.onLanguageChange("en")

        assertEquals("코엑스", viewModel.startField.input)
        assertFalse(viewModel.startField.isSearching)
    }

    @Test
    fun generate_sendsTheKoreanPlaceNames() {
        api.response = generated(option(1, 3010))
        viewModel.selectPlace(viewModel.startField, coex)
        viewModel.distanceInput = "3"
        assertTrue(viewModel.prepare("en"))

        viewModel.generate(onSuccess = {}, onFailure = {})

        val request = api.requests.single()
        assertEquals("Coex", request.startingPointName)
        assertEquals("코엑스", request.startingPointNameKo)
    }

    @Test
    fun generate_sendsNoPreferencesByDefault() {
        api.response = generated(option(1, 3010))

        generate()

        assertEquals(emptyList<String>(), api.requests.single().preferences)
        assertEquals("", api.requests.single().preferenceText)
    }

    @Test
    fun generate_sendsSelectedPreferencesAndText() {
        api.response = generated(option(1, 3010))
        viewModel.togglePreference(RoutePreference.EXACT_DISTANCE)
        viewModel.togglePreference(RoutePreference.FEW_SIGNALS)
        viewModel.onPreferenceTextChange("  riverside please  ")

        generate()

        assertEquals(listOf("few_signals", "exact_distance"), api.requests.single().preferences)
        assertEquals("riverside please", api.requests.single().preferenceText)
    }

    @Test
    fun togglePreference_flatAndHillsReplaceEachOther() {
        viewModel.togglePreference(RoutePreference.FLAT)
        viewModel.togglePreference(RoutePreference.FEW_SIGNALS)
        viewModel.togglePreference(RoutePreference.HILLS)
        assertEquals(setOf(RoutePreference.HILLS, RoutePreference.FEW_SIGNALS), viewModel.preferences)

        viewModel.togglePreference(RoutePreference.HILLS)
        assertEquals(setOf(RoutePreference.FEW_SIGNALS), viewModel.preferences)
    }

    @Test
    fun onPreferenceTextChange_limitsTheLength() {
        viewModel.onPreferenceTextChange("a".repeat(MAX_PREFERENCE_TEXT_LENGTH + 20))

        assertEquals(MAX_PREFERENCE_TEXT_LENGTH, viewModel.preferenceText.length)
    }

    @Test
    fun generate_withoutOptions_usesTheSingleRoute() {
        api.response = GeneratedRouteData(temporaryRouteId = 7, route = body(5000))

        assertTrue(generate())

        assertEquals(listOf(7), viewModel.options.map { it.temporaryRouteId })
        assertEquals(7, viewModel.generated?.temporaryRouteId)
    }

    @Test
    fun generate_failure_reportsTheError() {
        api.failGenerate = true

        assertFalse(generate())

        assertEquals(UiText.Resource(R.string.error_network), viewModel.error)
        assertNull(viewModel.generated)
    }

    @Test
    fun selectOption_switchesRouteAndIgnoresInvalidIndex() {
        api.response = generated(option(1, 3010), option(2, 3062))
        generate()

        viewModel.selectOption(1)
        assertEquals(1, viewModel.selectedOption)
        assertEquals(2, viewModel.generated?.temporaryRouteId)

        viewModel.selectOption(5)
        assertEquals(1, viewModel.selectedOption)
        assertEquals(2, viewModel.generated?.temporaryRouteId)
    }

    @Test
    fun save_isTrackedPerOption() {
        api.response = generated(option(1, 3010), option(2, 3062))
        generate()

        viewModel.selectOption(1)
        viewModel.save()
        assertEquals(SaveState.Saved, viewModel.saveState)
        assertEquals(listOf(2), api.savedIds)

        viewModel.selectOption(0)
        assertEquals(SaveState.Idle, viewModel.saveState)

        viewModel.selectOption(1)
        viewModel.save()
        assertEquals(listOf(2), api.savedIds)
    }

    @Test
    fun save_failureCanBeRetried() {
        api.response = generated(option(1, 3010))
        generate()
        api.failSave = true

        viewModel.save()
        assertEquals(SaveState.Failed(UiText.Resource(R.string.error_network)), viewModel.saveState)

        api.failSave = false
        viewModel.save()
        assertEquals(SaveState.Saved, viewModel.saveState)
        assertEquals(listOf(1), api.savedIds)
    }

    @Test
    fun reset_clearsOptionsAndSaveState() {
        api.response = generated(option(1, 3010), option(2, 3062))
        generate()
        viewModel.selectOption(1)
        viewModel.save()

        viewModel.reset()

        assertTrue(viewModel.options.isEmpty())
        assertEquals(0, viewModel.selectedOption)
        assertNull(viewModel.generated)
        assertEquals(SaveState.Idle, viewModel.saveState)
    }

    @Test
    fun prepare_requiresAStartPoint() {
        viewModel.distanceInput = "3"

        assertFalse(viewModel.prepare("en"))
        assertEquals(UiText.Resource(R.string.error_start_point_required), viewModel.error)
    }

    @Test
    fun prepare_rejectsTypedButUnselectedEndPoint() {
        viewModel.selectPoint(viewModel.startField, "Start", 126.952, 37.46)
        viewModel.onPlaceInputChange(viewModel.endField, "G")
        viewModel.distanceInput = "3"

        assertFalse(viewModel.prepare("en"))
        assertEquals(UiText.Resource(R.string.error_end_point_not_selected), viewModel.error)
    }

    @Test
    fun routeMode_withoutAnEndPointMakesALoop() {
        viewModel.selectPoint(viewModel.startField, "Start", 126.952, 37.46)
        viewModel.distanceInput = "3"

        assertTrue(viewModel.prepare("en"))
        assertNull(viewModel.pendingEnd)
    }

    @Test
    fun routeMode_withAnEndPointGoesToIt() {
        viewModel.selectPoint(viewModel.startField, "Start", 126.952, 37.46)
        viewModel.selectPoint(viewModel.endField, "End", 126.96, 37.47)
        viewModel.distanceInput = "3"

        assertTrue(viewModel.prepare("en"))
        assertEquals("End", viewModel.pendingEnd?.name)
    }

    @Test
    fun clearingTheEndPointGoesBackToALoop() {
        viewModel.selectPoint(viewModel.startField, "Start", 126.952, 37.46)
        viewModel.selectPoint(viewModel.endField, "End", 126.96, 37.47)
        viewModel.onPlaceInputChange(viewModel.endField, "")
        viewModel.distanceInput = "3"

        assertTrue(viewModel.prepare("en"))
        assertNull(viewModel.pendingEnd)
    }

    @Test
    fun planNextFromDistance_switchesToARouteLoop() {
        viewModel.selectPoint(viewModel.endField, "End", 126.96, 37.47)
        viewModel.changeGuidance(RunGuidance.FREE)

        viewModel.planNextFromDistance(6230)

        assertEquals(RunGuidance.ROUTE, viewModel.guidance)
        assertNull(viewModel.endField.selected)
        assertEquals("", viewModel.endField.input)
        assertEquals("6.2", viewModel.distanceInput)
    }

    @Test
    fun prepare_rejectsDistancesBelow500m() {
        viewModel.selectPoint(viewModel.startField, "Start", 126.952, 37.46)
        for (input in listOf("", "abc", "0.499", "-2")) {
            viewModel.distanceInput = input
            assertFalse(input, viewModel.prepare("en"))
            assertEquals(UiText.Resource(R.string.error_distance_min), viewModel.error)
        }
    }

    @Test
    fun prepare_acceptsExactly500m() {
        viewModel.selectPoint(viewModel.startField, "Start", 126.952, 37.46)
        viewModel.distanceInput = "0.5"

        assertTrue(viewModel.prepare("en"))
        assertEquals(500, viewModel.pendingDistanceMeters)
    }

    @Test
    fun regenerateRequestsNextWaypointVariationAndKeepsRouteInputs() {
        api.response = generated(option(1, 3010), option(2, 3060))
        viewModel.selectPoint(viewModel.startField, "Start", 126.952, 37.46)
        viewModel.distanceInput = "3"
        assertTrue(viewModel.prepare("en"))
        viewModel.generate(onSuccess = {}, onFailure = {})

        viewModel.regenerateRoutes()

        assertEquals(2, api.requests.size)
        assertEquals(0, api.requests[0].variation)
        assertEquals(1, api.requests[1].variation)
        assertEquals(3000, api.requests[1].distance)
        assertEquals(api.requests[0].startingPoint, api.requests[1].startingPoint)
    }

    @Test
    fun selectPoint_usesTheRealPlaceNameAndKeepsThePickedPoint() {
        api.response = generated(option(1, 3010))
        api.reversePlace = Place("국립민속박물관", "서울특별시 종로구 삼청로 37", GeoJsonPoint.of(126.97, 37.58))

        assertTrue(generate())

        val start = viewModel.startField.selected!!
        assertEquals("국립민속박물관", start.name)
        assertEquals("국립민속박물관", viewModel.startField.input)
        assertEquals(GeoJsonPoint.of(126.952, 37.46), start.point)
        assertEquals("국립민속박물관", api.requests.single().startingPointName)
        assertEquals(listOf(37.46 to 126.952), api.reverseRequests)
    }

    @Test
    fun selectPoint_keepsTheFallbackNameWhenLookupFails() {
        api.response = generated(option(1, 3010))
        api.failReverse = true

        assertTrue(generate())

        assertEquals("Start", viewModel.startField.selected?.name)
        assertEquals("Start", api.requests.single().startingPointName)
        assertFalse(viewModel.startField.isSearching)
    }

    private fun generate(): Boolean {
        viewModel.selectPoint(viewModel.startField, "Start", 126.952, 37.46)
        viewModel.distanceInput = "3"
        assertTrue(viewModel.prepare("en"))
        var succeeded = false
        viewModel.generate(onSuccess = { succeeded = true }, onFailure = { succeeded = false })
        return succeeded
    }

    private fun body(distance: Int) = RouteBody(
        distance = distance,
        briefing = "Briefing for $distance m",
        route = listOf(GeoJsonLineString(listOf(listOf(126.952, 37.46), listOf(126.953, 37.461)))),
    )

    private fun option(id: Int, distance: Int) = RouteOption(id, body(distance))

    private val coex = Place(
        name = "Coex",
        address = "513 Yeongdong-daero",
        point = GeoJsonPoint.of(127.059, 37.512),
        nameKo = "코엑스",
        addressKo = "서울 강남구 영동대로 513",
    )

    private fun generated(vararg options: RouteOption) = GeneratedRouteData(
        temporaryRouteId = options.first().temporaryRouteId,
        route = options.first().route,
        options = options.toList(),
    )

    private class RouteApi : FakeApiService() {
        var response: GeneratedRouteData? = null
        var failGenerate = false
        var failSave = false
        var savedRouteId: Int? = null
        var failShare = false
        val shareRequests = mutableListOf<ShareRouteRequest>()
        val linkRequests = mutableListOf<RouteLinkRequest>()
        var failLink = false
        var reversePlace: Place? = null
        var failReverse = false
        val requests = mutableListOf<GenerateRouteRequest>()
        val savedIds = mutableListOf<Int>()
        val reverseRequests = mutableListOf<Pair<Double, Double>>()
        val translateRequests = mutableListOf<Triple<String, String, String>>()
        var failTranslate = false

        override suspend fun translatePlace(name: String, address: String, language: String): ApiResponse<PlaceName> {
            translateRequests += Triple(name, address, language)
            if (failTranslate) throw IOException("offline")
            return ApiResponse(status = "success", data = PlaceName("COEX Mall", "513 Yeongdong-daero, Gangnam-gu, Seoul"))
        }

        override suspend fun generateRoute(body: GenerateRouteRequest): ApiResponse<GeneratedRouteData> {
            requests += body
            if (failGenerate) throw IOException("offline")
            return ApiResponse(status = "success", data = response)
        }

        override suspend fun getElevations(body: ElevationLookupRequest): ApiResponse<ElevationData> =
            throw IOException("offline")
        override suspend fun reversePlace(latitude: Double, longitude: Double, language: String): ApiResponse<Place> {
            reverseRequests += latitude to longitude
            if (failReverse) throw IOException("offline")
            return ApiResponse(status = "success", data = reversePlace)
        }

        override suspend fun createRouteLink(body: RouteLinkRequest): ApiResponse<RouteLinkCreated> {
            linkRequests += body
            if (failLink) throw IOException("offline")
            val id = body.temporaryRouteId ?: requireNotNull(body.routeId)
            return ApiResponse(status = "success", data = RouteLinkCreated("token-$id", "/r/token-$id", id))
        }

        override suspend fun saveRoute(body: SaveRouteRequest): SaveRouteResponse {
            if (failSave) throw IOException("offline")
            savedIds += requireNotNull(body.temporaryRouteId)
            return SaveRouteResponse(status = "success", routeId = savedRouteId)
        }

        override suspend fun shareRoute(body: ShareRouteRequest): ApiResponse<SharedRoute> {
            shareRequests += body
            if (failShare) throw IOException("offline")
            val shared = SharedRoute(
                id = 40 + shareRequests.size,
                routeId = body.routeId ?: 77,
                title = body.title,
                sharedBy = "runner",
                sharedAt = "2026-11-05T00:00:00Z",
                distance = 3010,
            )
            return ApiResponse(status = "success", data = shared)
        }
    }

}
