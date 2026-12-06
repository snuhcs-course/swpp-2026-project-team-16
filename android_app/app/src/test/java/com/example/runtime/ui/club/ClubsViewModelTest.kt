package com.example.runtime.ui.club

import com.example.runtime.R
import com.example.runtime.data.remote.ApiResponse
import com.example.runtime.data.remote.CreateClubRequest
import com.example.runtime.data.remote.MeetupReview
import com.example.runtime.data.remote.RunningClub
import com.example.runtime.data.remote.RunningGroup
import com.example.runtime.data.repository.ClubRepository
import com.example.runtime.testing.FakeApiService
import com.example.runtime.testing.MainDispatcherRule
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.group.GroupActionState
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class ClubsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = ClubApi()
    private val viewModel by lazy { ClubsViewModel(ClubRepository(api)) }

    @Test
    fun refresh_loadsAllClubs() {
        viewModel.refresh()

        assertEquals(listOf(1, 2), viewModel.clubs.map { it.id })
        assertEquals(listOf("all" to null), api.queries)
    }

    @Test
    fun filterAndSearch_reloadWithTheirQuery() {
        viewModel.changeFilter(ClubFilter.MINE)
        viewModel.search("  Han River ")
        viewModel.search("Han River")

        assertEquals(listOf("mine" to null, "mine" to "Han River"), api.queries)
    }

    @Test
    fun loadDetail_loadsTheClubAndItsReviews() {
        viewModel.loadDetail(2)

        assertEquals(2, viewModel.detail?.id)
        assertEquals(listOf(3), viewModel.detail?.upcomingMeetups?.map { it.id })
        assertEquals(listOf(11), viewModel.reviews?.map { it.id })
    }

    @Test
    fun loadDetail_showsAnError() {
        api.failDetail = true

        viewModel.loadDetail(2)

        assertEquals(UiText.Resource(R.string.error_club_not_found), viewModel.detailError)
        assertNull(viewModel.reviews)
    }

    @Test
    fun join_updatesTheDetailAndTheList() {
        viewModel.refresh()
        viewModel.loadDetail(2)
        var joined = false

        viewModel.join { joined = true }

        assertTrue(joined)
        assertEquals(true, viewModel.detail?.isMember)
        val summary = viewModel.clubs.first { it.id == 2 }
        assertEquals(2, summary.memberCount)
        assertTrue(summary.upcomingMeetups.isEmpty())
    }

    @Test
    fun leave_dropsTheClubFromMyClubs() {
        viewModel.changeFilter(ClubFilter.MINE)
        viewModel.loadDetail(1)

        viewModel.leave()

        assertEquals(false, viewModel.detail?.isMember)
        assertEquals(listOf(2), viewModel.clubs.map { it.id })
    }

    @Test
    fun leave_failureShowsTheError() {
        viewModel.loadDetail(1)
        api.failLeave = true

        viewModel.leave()

        assertEquals(GroupActionState.Failed(UiText.Resource(R.string.error_club_owner_leave)), viewModel.actionState)
    }

    @Test
    fun delete_removesTheClub() {
        viewModel.refresh()
        viewModel.loadDetail(1)
        var deleted = false

        viewModel.delete { deleted = true }

        assertTrue(deleted)
        assertEquals(listOf(1), api.deleted)
        assertEquals(listOf(2), viewModel.clubs.map { it.id })
        assertNull(viewModel.detail)
    }

    @Test
    fun create_requiresAName() {
        viewModel.create("   ", "", "") {}

        assertTrue(api.created.isEmpty())
        assertEquals(GroupActionState.Failed(UiText.Resource(R.string.error_club_name_required)), viewModel.createState)
    }

    @Test
    fun create_trimsTheFieldsAndOpensTheClub() {
        var createdId: Int? = null

        viewModel.create("  Dawn Runners ", " Easy pace ", " Yeouido ") { createdId = it }

        assertEquals(CreateClubRequest("Dawn Runners", "Easy pace", "Yeouido"), api.created.single())
        assertEquals(9, createdId)
        assertEquals(9, viewModel.detail?.id)
        assertEquals(emptyList<MeetupReview>(), viewModel.reviews)
        assertEquals(GroupActionState.Idle, viewModel.createState)
    }

    @Test
    fun reset_clearsEverything() {
        viewModel.showingClubs = true
        viewModel.changeFilter(ClubFilter.MINE)
        viewModel.loadDetail(2)

        viewModel.reset()

        assertFalse(viewModel.showingClubs)
        assertEquals(ClubFilter.ALL, viewModel.filter)
        assertTrue(viewModel.clubs.isEmpty())
        assertNull(viewModel.detail)
    }

    private class ClubApi : FakeApiService() {
        val queries = mutableListOf<Pair<String, String?>>()
        val created = mutableListOf<CreateClubRequest>()
        val deleted = mutableListOf<Int>()
        var failDetail = false
        var failLeave = false

        override suspend fun clubs(filter: String, query: String?): ApiResponse<List<RunningClub>> {
            queries += filter to query
            return ApiResponse(status = "success", data = listOf(summary(1, isMember = true), summary(2)))
        }

        override suspend fun club(clubId: Int): ApiResponse<RunningClub> {
            if (failDetail) throw httpError(404, "Club not found.")
            return ApiResponse(status = "success", data = detail(clubId, isMember = clubId == 1))
        }

        override suspend fun clubReviews(clubId: Int) = ApiResponse(
            status = "success",
            data = listOf(
                MeetupReview(11, 5, "Fun", "runner", "2026-11-05T09:00:00Z", meetupId = 3, meetupTitle = "Night run", meetupMeetAt = "2026-11-04T12:00:00Z")
            ),
        )

        override suspend fun joinClub(clubId: Int) =
            ApiResponse(status = "success", data = detail(clubId, isMember = true).copy(memberCount = 2))

        override suspend fun leaveClub(clubId: Int): ApiResponse<RunningClub> {
            if (failLeave) throw httpError(400, "The owner can't leave. Delete the club instead.")
            return ApiResponse(status = "success", data = detail(clubId, isMember = false))
        }

        override suspend fun deleteClub(clubId: Int): ApiResponse<Unit> {
            deleted += clubId
            return ApiResponse(status = "success")
        }

        override suspend fun createClub(body: CreateClubRequest): ApiResponse<RunningClub> {
            created += body
            return ApiResponse(status = "success", data = detail(9, isMember = true))
        }

        private fun httpError(code: Int, message: String) =
            HttpException(Response.error<Any>(code, """{"status":"error","message":"$message"}""".toResponseBody()))

        private fun summary(id: Int, isMember: Boolean = false) =
            RunningClub(id = id, name = "Club $id", owner = "owner", memberCount = 1, isMember = isMember)

        private fun detail(id: Int, isMember: Boolean) = summary(id, isMember).copy(
            members = listOf("owner"),
            upcomingMeetups = listOf(
                RunningGroup(
                    id = 3,
                    title = "Night run",
                    host = "owner",
                    routeId = 30,
                    routeDistance = 5000,
                    capacity = 4,
                    memberCount = 1,
                    meetAt = "2026-11-05T12:00:00Z",
                    joinDeadline = "2026-11-05T10:00:00Z",
                    status = "open",
                    clubId = id,
                    clubName = "Club $id",
                )
            ),
        )
    }
}
