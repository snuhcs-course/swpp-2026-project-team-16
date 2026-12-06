package com.example.runtime.ui.common

import com.example.runtime.R
import com.example.runtime.data.remote.NoConnectivityException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.UnknownHostException

class ServerMessageTest {

    @Test
    fun mapsKnownAuthMessages() {
        val cases = mapOf(
            "Email already exists" to R.string.error_email_exists,
            "Enter a valid email address" to R.string.error_email_invalid,
            "Password must be at least 8 characters" to R.string.error_password_short,
            "Invalid email or password" to R.string.error_invalid_credentials,
            "Email and password are required" to R.string.error_email_password_required,
            "Invalid Google credential." to R.string.error_google_invalid,
            "A verified Google email is required" to R.string.error_google_email_unverified,
            "Multiple accounts use this email" to R.string.error_google_multiple_accounts,
            "Authentication credentials were not provided." to R.string.error_auth_required,
            "This nickname is already taken." to R.string.error_nickname_taken,
            "You can't follow this user." to R.string.error_follow_blocked,
            "You can't block yourself." to R.string.error_block_self,
            "You can't invite this user." to R.string.error_invite_blocked,
        )
        for ((message, resource) in cases) {
            assertEquals(message, UiText.Resource(resource), httpError(400, message).toUiText())
        }
    }

    @Test
    fun mapsClubAndMeetupReviewMessages() {
        val cases = mapOf(
            "Club not found." to R.string.error_club_not_found,
            "Join this club to create a club meetup." to R.string.error_club_meetup_members,
            "The owner can't leave. Delete the club instead." to R.string.error_club_owner_leave,
            "You can review this meetup after it starts." to R.string.error_meetup_review_early,
            "You already reviewed this meetup." to R.string.error_meetup_already_reviewed,
        )
        for ((message, resource) in cases) {
            assertEquals(message, UiText.Resource(resource), httpError(400, message).toUiText())
        }
    }

    @Test
    fun keepsUnknownMessagesAsText() {
        assertEquals(UiText.Plain("Something new"), httpError(400, "Something new").toUiText())
    }

    @Test
    fun usesStatusCodeWhenThereIsNoMessage() {
        val error = HttpException(Response.error<Unit>(502, "".toResponseBody(null)))
        assertEquals(UiText.Resource(R.string.error_request_failed, listOf(502)), error.toUiText())
    }

    @Test
    fun mapsThrottledRequests() {
        val body = """{"detail": "Request was throttled. Expected available in 42 seconds."}"""
        val error = HttpException(Response.error<Unit>(429, body.toResponseBody("application/json".toMediaType())))
        assertEquals(UiText.Resource(R.string.error_too_many_attempts), error.toUiText())
    }

    @Test
    fun mapsNetworkErrors() {
        assertEquals(UiText.Resource(R.string.error_network), IOException("timeout").toUiText())
    }

    @Test
    fun mapsOfflineErrors() {
        assertEquals(UiText.Resource(R.string.error_offline), NoConnectivityException().toUiText())
        assertEquals(UiText.Resource(R.string.error_offline), UnknownHostException("example.com").toUiText())
    }

    private fun httpError(code: Int, message: String) = HttpException(
        Response.error<Unit>(
            code,
            """{"status": "error", "message": "$message"}""".toResponseBody("application/json".toMediaType()),
        )
    )
}
