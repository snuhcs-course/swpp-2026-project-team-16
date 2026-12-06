package com.example.runtime.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ApiResponse<T>(
    val status: String,
    val message: String? = null,
    val data: T? = null,
) {
    fun requireData(): T = data ?: throw EmptyResponseException(message)
}

@Serializable
data class GeoJsonPoint(
    val coordinates: List<Double>,
    val type: String = "Point",
) {
    companion object {
        fun of(longitude: Double, latitude: Double) = GeoJsonPoint(listOf(longitude, latitude))
    }
}

@Serializable
data class GeoJsonLineString(
    val coordinates: List<List<Double>>,
    val type: String = "LineString",
)

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    @SerialName("display_name") val displayName: String = "",
)

@Serializable
data class NameAvailability(val available: Boolean)

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
)

@Serializable
data class GoogleLoginRequest(
    val credential: String,
)

@Serializable
data class PasswordResetRequest(
    val email: String,
)

@Serializable
data class PasswordResetConfirmRequest(
    val email: String,
    val code: String,
    @SerialName("new_password") val newPassword: String,
)

@Serializable
data class AuthData(
    val username: String,
    val email: String,
    val token: String,
)

@Serializable
data class ProfileData(
    val username: String,
    val email: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("status_message") val statusMessage: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("follower_count") val followerCount: Int = 0,
    @SerialName("following_count") val followingCount: Int = 0,
    @SerialName("invite_count") val inviteCount: Int = 0,
    @SerialName("unread_notification_count") val unreadNotificationCount: Int = 0,
    @SerialName("has_password") val hasPassword: Boolean = true,
    @SerialName("show_activity_summary") val showActivitySummary: Boolean = true,
)

@Serializable
data class AppNotification(
    val id: Int,
    val kind: String,
    val title: String,
    val body: String,
    val actor: String? = null,
    @SerialName("group_id") val groupId: Int? = null,
    @SerialName("post_id") val postId: Int? = null,
    @SerialName("shared_route_id") val sharedRouteId: Int? = null,
    val read: Boolean = false,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class NotificationPage(
    @SerialName("unread_count") val unreadCount: Int,
    val items: List<AppNotification>,
)

@Serializable
data class UnreadCount(@SerialName("unread_count") val unreadCount: Int)

@Serializable
data class ReadNotificationRequest(val id: Int? = null)

@Serializable
data class DeviceRequest(val token: String)

@Serializable
data class DeleteAccountRequest(val password: String? = null)

@Serializable
data class ChangePasswordRequest(
    @SerialName("current_password") val currentPassword: String? = null,
    @SerialName("new_password") val newPassword: String,
)

@Serializable
data class UserProfile(
    val username: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("status_message") val statusMessage: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_me") val isMe: Boolean = false,
    @SerialName("follower_count") val followerCount: Int = 0,
    @SerialName("following_count") val followingCount: Int = 0,
    @SerialName("is_following") val isFollowing: Boolean = false,
    @SerialName("is_blocked") val isBlocked: Boolean = false,
    @SerialName("shared_routes") val sharedRoutes: List<SharedRoute> = emptyList(),
    val groups: List<RunningGroup> = emptyList(),
    val posts: List<BoardPost> = emptyList(),
    @SerialName("activity_summary") val activitySummary: ActivitySummary? = null,
)

@Serializable
data class SummaryBadge(
    val id: String,
    val title: String,
    val description: String = "",
    @SerialName("earned_at") val earnedAt: String? = null,
)

@Serializable
data class ActivitySummary(
    val public: Boolean = true,
    @SerialName("month_distance_m") val monthDistanceMeters: Int = 0,
    @SerialName("month_runs") val monthRuns: Int = 0,
    @SerialName("total_distance_m") val totalDistanceMeters: Int = 0,
    @SerialName("current_streak") val currentStreak: Int = 0,
    val badges: List<SummaryBadge> = emptyList(),
)

@Serializable
data class ActivitySummaryVisibilityRequest(
    @SerialName("show_activity_summary") val showActivitySummary: Boolean,
)

@Serializable
data class FollowState(
    @SerialName("follower_count") val followerCount: Int,
    @SerialName("following_count") val followingCount: Int,
    @SerialName("is_following") val isFollowing: Boolean,
)

@Serializable
data class BlockState(
    @SerialName("follower_count") val followerCount: Int,
    @SerialName("following_count") val followingCount: Int,
    @SerialName("is_following") val isFollowing: Boolean,
    @SerialName("is_blocked") val isBlocked: Boolean,
)

@Serializable
data class AnonymousBlock(
    val id: Int,
    @SerialName("source_title") val sourceTitle: String = "",
    @SerialName("blocked_at") val blockedAt: String = "",
)

@Serializable
data class BlockedUser(
    val username: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("blocked_at") val blockedAt: String = "",
)

@Serializable
data class FollowUser(
    val username: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_following") val isFollowing: Boolean = false,
    @SerialName("is_me") val isMe: Boolean = false,
)

@Serializable
data class ProfileUpdateRequest(
    @SerialName("display_name") val displayName: String,
    @SerialName("status_message") val statusMessage: String,
)

@Serializable
data class GenerateRouteRequest(
    @SerialName("starting_point") val startingPoint: GeoJsonPoint,
    val distance: Int,
    val language: String? = null,
    @SerialName("end_point") val endPoint: GeoJsonPoint? = null,
    @SerialName("starting_point_name") val startingPointName: String? = null,
    @SerialName("end_point_name") val endPointName: String? = null,
    @SerialName("starting_point_name_ko") val startingPointNameKo: String? = null,
    @SerialName("end_point_name_ko") val endPointNameKo: String? = null,
    val preferences: List<String> = emptyList(),
    @SerialName("preference_text") val preferenceText: String = "",
    val variation: Int = 0,
)

@Serializable
data class ElevationCoordinate(
    val latitude: Double,
    val longitude: Double,
)

@Serializable
data class ElevationLookupRequest(
    val coordinates: List<ElevationCoordinate>,
)

@Serializable
data class ElevationData(
    val elevations: List<Double>,
)

@Serializable
data class Place(
    val name: String,
    val address: String,
    val point: GeoJsonPoint,
    @SerialName("name_ko") val nameKo: String? = null,
    @SerialName("address_ko") val addressKo: String? = null,
)

@Serializable
data class PlaceName(
    val name: String,
    val address: String = "",
)

@Serializable
data class GeneratedRouteData(
    @SerialName("temporary_route_id") val temporaryRouteId: Int,
    val route: RouteBody,
    val options: List<RouteOption> = emptyList(),
)

@Serializable
data class RouteOption(
    @SerialName("temporary_route_id") val temporaryRouteId: Int,
    val route: RouteBody,
)

@Serializable
data class RouteBody(
    val distance: Int,
    val briefing: String,
    val route: List<GeoJsonLineString>,
    @SerialName("is_shortest_path") val isShortestPath: Boolean = false,
    @SerialName("traffic_light_count") val trafficLightCount: Int? = null,
    @SerialName("elevation_gain_m") val elevationGainM: Int? = null,
)

@Serializable
data class RenameRouteRequest(
    val name: String,
)

@Serializable
data class RenamedRoute(
    val id: Int,
    val name: String,
)

@Serializable
data class SaveRouteRequest(
    @SerialName("temporary_route_id") val temporaryRouteId: Int? = null,
    @SerialName("route_id") val routeId: Int? = null,
)

@Serializable
data class RouteLinkRequest(
    @SerialName("route_id") val routeId: Int? = null,
    @SerialName("temporary_route_id") val temporaryRouteId: Int? = null,
)

@Serializable
data class RouteLinkCreated(
    val token: String,
    val path: String,
    @SerialName("route_id") val routeId: Int,
)

@Serializable
data class RouteLinkData(
    val token: String,
    @SerialName("route_id") val routeId: Int,
    val title: String,
    val distance: Int,
    val briefing: String = "",
    @SerialName("start_name") val startName: String = "",
    @SerialName("end_name") val endName: String = "",
    val source: String = "generated",
    val route: List<GeoJsonLineString> = emptyList(),
    @SerialName("shared_route_id") val sharedRouteId: Int? = null,
)

@Serializable
data class SaveRouteResponse(
    val status: String,
    val message: String? = null,
    @SerialName("route_id") val routeId: Int? = null,
)

@Serializable
data class SavedRoute(
    val id: Int,
    val name: String = "",
    val distance: Int,
    val briefing: String,
    val route: List<GeoJsonLineString>,
    @SerialName("start_name") val startName: String = "",
    @SerialName("end_name") val endName: String = "",
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("saved_at") val savedAt: String,
)

@Serializable
data class RecordRunRequest(
    @SerialName("route_id") val routeId: Int? = null,
    @SerialName("temporary_route_id") val temporaryRouteId: Int? = null,
    @SerialName("distance_m") val distanceMeters: Int,
    @SerialName("duration_s") val durationSeconds: Long,
    @SerialName("group_id") val groupId: Int? = null,
    val plan: RunPlan? = null,
    val splits: List<Long> = emptyList(),
    @SerialName("off_route_count") val offRouteCount: Int = 0,
    @SerialName("off_route_seconds") val offRouteSeconds: Long = 0,
    val path: List<List<Double>>? = null,
    @SerialName("start_name") val startName: String? = null,
    @SerialName("client_id") val clientId: String? = null,
    @SerialName("finished_at") val finishedAt: String? = null,
)

@Serializable
data class RunPlan(
    @SerialName("run_type") val runType: String,
    @SerialName("distance_m") val distanceMeters: Int,
    @SerialName("pace_min_s") val paceMinSeconds: Int,
    @SerialName("pace_max_s") val paceMaxSeconds: Int,
    val intensity: String = "",
    @SerialName("route_preferences") val routePreferences: List<String> = emptyList(),
    val summary: String = "",
    @SerialName("alert_on_slow") val alertOnSlow: Boolean = false,
    @SerialName("alert_on_fast") val alertOnFast: Boolean = false,
    @SerialName("pace_segments") val paceSegments: List<PaceSegment> = emptyList(),
    val condition: String? = null,
    val focus: String? = null,
    @SerialName("coach_note") val coachNote: String = "",
)

@Serializable
data class PaceSegment(
    @SerialName("start_m") val startMeters: Int,
    @SerialName("end_m") val endMeters: Int,
    @SerialName("pace_min_s") val paceMinSeconds: Int,
    @SerialName("pace_max_s") val paceMaxSeconds: Int,
)

@Serializable
data class RunPlanRequest(
    val text: String,
    @SerialName("distance_m") val distanceMeters: Int? = null,
    @SerialName("pace_min_s") val paceMinSeconds: Int? = null,
    @SerialName("pace_max_s") val paceMaxSeconds: Int? = null,
    @SerialName("alert_on_slow") val alertOnSlow: Boolean = false,
    @SerialName("alert_on_fast") val alertOnFast: Boolean = false,
)

@Serializable
data class LiveRunCoachRequest(
    @SerialName("completed_km") val completedKilometer: Int,
    @SerialName("distance_m") val distanceMeters: Int,
    @SerialName("elapsed_s") val elapsedSeconds: Long,
    @SerialName("split_paces_s") val splitPacesSeconds: List<Int>,
    val plan: RunPlan? = null,
    @SerialName("next_target_pace_min_s") val nextTargetPaceMinSeconds: Int? = null,
    @SerialName("next_target_pace_max_s") val nextTargetPaceMaxSeconds: Int? = null,
    @SerialName("upcoming_hills") val upcomingHills: List<LiveRunCoachHill> = emptyList(),
)

@Serializable
data class LiveRunCoachHill(
    @SerialName("distance_ahead_m") val distanceAheadMeters: Int,
    @SerialName("length_m") val lengthMeters: Int,
)

@Serializable
data class LiveRunCoachResponse(val message: String)

@Serializable
data class RunningStyle(
    val purpose: String? = null,
    @SerialName("run_types") val runTypes: List<String> = emptyList(),
    @SerialName("comfortable_pace_s") val comfortablePaceSeconds: Int? = null,
    @SerialName("weekly_runs") val weeklyRuns: Int? = null,
    val note: String = "",
)

@Serializable
data class NextRunRecommendation(
    @SerialName("rest_days") val restDays: Int,
    val reason: String,
    val plan: RunPlan,
)

@Serializable
data class RunReport(
    val comment: String,
    val recommendation: NextRunRecommendation? = null,
    @SerialName("run_id") val runId: Int? = null,
    @SerialName("distance_m") val distanceMeters: Int? = null,
    @SerialName("duration_s") val durationSeconds: Long? = null,
    @SerialName("split_durations") val splitDurations: List<Long> = emptyList(),
    @SerialName("off_route_count") val offRouteCount: Int = 0,
    @SerialName("off_route_seconds") val offRouteSeconds: Long = 0,
    @SerialName("finished_at") val finishedAt: String? = null,
    val plan: RunPlan? = null,
    val rating: Int? = null,
)

@Serializable
data class ReportArchiveItem(
    @SerialName("run_id") val runId: Int,
    @SerialName("finished_at") val finishedAt: String,
    @SerialName("distance_m") val distanceMeters: Int,
    @SerialName("duration_s") val durationSeconds: Long,
    @SerialName("average_pace_s") val averagePaceSeconds: Int? = null,
    @SerialName("route_distance") val routeDistance: Int = 0,
    @SerialName("start_name") val startName: String = "",
    @SerialName("end_name") val endName: String = "",
    @SerialName("shared_title") val sharedTitle: String = "",
    val source: String = "generated",
    @SerialName("run_type") val runType: String? = null,
    @SerialName("in_range_count") val inRangeCount: Int = 0,
    @SerialName("judged_split_count") val judgedSplitCount: Int = 0,
    val comment: String = "",
)

@Serializable
data class RateRunRequest(val rating: Int)

@Serializable
data class RunRating(val id: Int, val rating: Int)

@Serializable
data class RunRecord(
    val id: Int,
    @SerialName("route_id") val routeId: Int,
    @SerialName("shared_route_id") val sharedRouteId: Int? = null,
    @SerialName("course_record") val courseRecord: CourseRecord? = null,
)

@Serializable
data class RunHistoryItem(
    val id: Int,
    @SerialName("route_id") val routeId: Int,
    @SerialName("distance_m") val distanceMeters: Int,
    @SerialName("duration_s") val durationSeconds: Long,
    @SerialName("finished_at") val finishedAt: String,
    @SerialName("route_distance") val routeDistance: Int,
    @SerialName("start_name") val startName: String = "",
    @SerialName("end_name") val endName: String = "",
    @SerialName("shared_route_id") val sharedRouteId: Int? = null,
    @SerialName("shared_title") val sharedTitle: String = "",
    @SerialName("is_saved") val isSaved: Boolean = false,
    val route: List<GeoJsonLineString> = emptyList(),
    val source: String = "generated",
    @SerialName("kudos_count") val kudosCount: Int = 0,
)

@Serializable
data class ShareRouteRequest(
    @SerialName("route_id") val routeId: Int? = null,
    val title: String,
    val description: String,
    @SerialName("temporary_route_id") val temporaryRouteId: Int? = null,
)

@Serializable
data class SharedRoute(
    val id: Int,
    @SerialName("route_id") val routeId: Int,
    val title: String,
    val description: String = "",
    @SerialName("shared_by") val sharedBy: String,
    @SerialName("shared_at") val sharedAt: String,
    val distance: Int,
    @SerialName("start_name") val startName: String = "",
    @SerialName("end_name") val endName: String = "",
    @SerialName("run_count") val runCount: Int = 0,
    @SerialName("is_mine") val isMine: Boolean = false,
    @SerialName("review_count") val reviewCount: Int = 0,
    @SerialName("rating_average") val ratingAverage: Double? = null,
    val briefing: String = "",
    val route: List<GeoJsonLineString> = emptyList(),
    @SerialName("rating_counts") val ratingCounts: Map<String, Int> = emptyMap(),
    @SerialName("can_review") val canReview: Boolean = false,
    @SerialName("my_review_id") val myReviewId: Int? = null,
    @SerialName("distance_from_me_m") val distanceFromMe: Int? = null,
    @SerialName("recommend_reason") val recommendReason: String? = null,
)

@Serializable
data class RouteReview(
    val id: Int,
    val rating: Int,
    val comment: String = "",
    val author: String,
    @SerialName("created_at") val createdAt: String,
    val edited: Boolean = false,
    @SerialName("is_mine") val isMine: Boolean = false,
)

@Serializable
data class ReviewRequest(
    val rating: Int,
    val comment: String,
)

@Serializable
data class RunningGroup(
    val id: Int,
    val title: String,
    val description: String = "",
    val host: String,
    @SerialName("route_id") val routeId: Int,
    @SerialName("route_distance") val routeDistance: Int,
    @SerialName("start_name") val startName: String = "",
    val capacity: Int,
    @SerialName("member_count") val memberCount: Int,
    @SerialName("meet_at") val meetAt: String,
    @SerialName("join_deadline") val joinDeadline: String,
    val status: String,
    @SerialName("closing_soon") val closingSoon: Boolean = false,
    @SerialName("is_member") val isMember: Boolean = false,
    @SerialName("is_host") val isHost: Boolean = false,
    @SerialName("is_private") val isPrivate: Boolean = false,
    @SerialName("club_id") val clubId: Int? = null,
    @SerialName("club_name") val clubName: String? = null,
    @SerialName("can_review") val canReview: Boolean = false,
    @SerialName("my_invite_id") val myInviteId: Int? = null,
    @SerialName("distance_from_me_m") val distanceFromMe: Int? = null,
    val route: List<GeoJsonLineString> = emptyList(),
    val members: List<String> = emptyList(),
    val ranking: List<GroupRanking> = emptyList(),
)

@Serializable
data class GroupRanking(
    val rank: Int,
    val username: String,
    @SerialName("pace_s_per_km") val paceSecondsPerKm: Int,
    @SerialName("distance_m") val distanceMeters: Int,
    @SerialName("duration_s") val durationSeconds: Long,
    @SerialName("is_me") val isMe: Boolean = false,
)

@Serializable
data class CreateGroupRequest(
    @SerialName("route_id") val routeId: Int,
    val title: String,
    val description: String,
    val capacity: Int,
    @SerialName("meet_at") val meetAt: String,
    @SerialName("join_deadline") val joinDeadline: String,
    @SerialName("is_private") val isPrivate: Boolean = false,
    val password: String? = null,
    @SerialName("club_id") val clubId: Int? = null,
)

@Serializable
data class JoinGroupRequest(val password: String? = null)

@Serializable
data class GroupInvite(
    val id: Int,
    val inviter: String,
    @SerialName("created_at") val createdAt: String,
    val group: RunningGroup,
)

@Serializable
data class InvitableFriend(
    val username: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("is_member") val isMember: Boolean = false,
    @SerialName("is_invited") val isInvited: Boolean = false,
)

@Serializable
data class InviteRequest(val username: String)

@Serializable
data class GroupMessage(
    val id: Int,
    val author: String,
    val text: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("is_mine") val isMine: Boolean = false,
)

@Serializable
data class SendMessageRequest(val text: String)

@Serializable
data class BoardPost(
    val id: Int,
    val title: String,
    val body: String,
    val author: String? = null,
    val anonymous: Boolean = true,
    @SerialName("is_mine") val isMine: Boolean = false,
    @SerialName("created_at") val createdAt: String,
    val edited: Boolean = false,
    @SerialName("like_count") val likeCount: Int = 0,
    @SerialName("scrap_count") val scrapCount: Int = 0,
    @SerialName("comment_count") val commentCount: Int = 0,
    @SerialName("photo_count") val photoCount: Int = 0,
    @SerialName("preview_photo_url") val previewPhotoUrl: String? = null,
    val photos: List<BoardPhoto>? = null,
    val liked: Boolean = false,
    val scrapped: Boolean = false,
    val reported: Boolean = false,
    val comments: List<BoardComment> = emptyList(),
)

@Serializable
data class BoardPhoto(val id: Int, val url: String)

@Serializable
data class BoardComment(
    val id: Int,
    val body: String,
    val author: String? = null,
    val anonymous: Boolean = true,
    @SerialName("anonymous_number") val anonymousNumber: Int? = null,
    @SerialName("is_post_author") val isPostAuthor: Boolean = false,
    @SerialName("is_mine") val isMine: Boolean = false,
    val reported: Boolean = false,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class PostRequest(
    val title: String,
    val body: String,
    val anonymous: Boolean? = null,
)

@Serializable
data class CommentRequest(val body: String, val anonymous: Boolean)

@Serializable
data class ReportRequest(val reason: String)

@Serializable
data class ReportResult(val hidden: Boolean = false)

@Serializable
data class WeatherBriefing(
    val temperature: Double,
    @SerialName("apparent_temperature") val apparentTemperature: Double? = null,
    val humidity: Int? = null,
    @SerialName("wind_speed") val windSpeed: Double? = null,
    @SerialName("precipitation_probability") val precipitationProbability: Int? = null,
    val condition: String,
    @SerialName("condition_label") val conditionLabel: String,
    @SerialName("weather_tip") val weatherTip: String,
    val pm10: Int? = null,
    @SerialName("pm2_5") val pm25: Int? = null,
    @SerialName("air_grade") val airGrade: String? = null,
    @SerialName("air_label") val airLabel: String? = null,
    @SerialName("air_tip") val airTip: String? = null,
)

@Serializable
data class ChallengeGoals(
    @SerialName("weekly_goal_m") val weeklyGoalMeters: Int = 0,
    @SerialName("monthly_goal_m") val monthlyGoalMeters: Int = 0,
    @SerialName("week_m") val weekMeters: Int = 0,
    @SerialName("month_m") val monthMeters: Int = 0,
)

@Serializable
data class ChallengeStreak(val current: Int = 0, val best: Int = 0)

@Serializable
data class ChallengeTotals(val runs: Int = 0, @SerialName("distance_m") val distanceMeters: Int = 0)

@Serializable
data class PersonalBest(val value: Int, val date: String)

@Serializable
data class Badge(
    val id: String,
    val title: String,
    val description: String,
    val earned: Boolean,
    @SerialName("earned_at") val earnedAt: String? = null,
    val progress: Int = 0,
    val target: Int = 1,
)

@Serializable
data class ChallengeSummary(
    val goals: ChallengeGoals,
    val streak: ChallengeStreak,
    val totals: ChallengeTotals,
    @SerialName("personal_bests") val personalBests: Map<String, PersonalBest?> = emptyMap(),
    val badges: List<Badge> = emptyList(),
)

@Serializable
data class GoalsRequest(
    @SerialName("weekly_goal_m") val weeklyGoalMeters: Int,
    @SerialName("monthly_goal_m") val monthlyGoalMeters: Int,
)

@Serializable
data class GoalsResponse(
    @SerialName("weekly_goal_m") val weeklyGoalMeters: Int,
    @SerialName("monthly_goal_m") val monthlyGoalMeters: Int,
)
