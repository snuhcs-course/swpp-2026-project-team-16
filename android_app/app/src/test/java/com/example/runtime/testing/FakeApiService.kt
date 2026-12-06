package com.example.runtime.testing

import com.example.runtime.data.remote.ActivitySummary
import com.example.runtime.data.remote.ActivitySummaryVisibilityRequest
import com.example.runtime.data.remote.AnonymousBlock
import com.example.runtime.data.remote.ApiResponse
import com.example.runtime.data.remote.ApiService
import com.example.runtime.data.remote.CourseLeaderboard
import com.example.runtime.data.remote.RouteLinkCreated
import com.example.runtime.data.remote.RouteLinkData
import com.example.runtime.data.remote.RouteLinkRequest
import com.example.runtime.data.remote.ReportArchiveItem
import com.example.runtime.data.remote.ElevationData
import com.example.runtime.data.remote.ElevationLookupRequest
import com.example.runtime.data.remote.AuthData
import com.example.runtime.data.remote.GenerateRouteRequest
import com.example.runtime.data.remote.GeneratedRouteData
import com.example.runtime.data.remote.GoogleLoginRequest
import com.example.runtime.data.remote.LoginRequest
import com.example.runtime.data.remote.NameAvailability
import com.example.runtime.data.remote.PasswordResetConfirmRequest
import com.example.runtime.data.remote.PasswordResetRequest
import com.example.runtime.data.remote.Place
import com.example.runtime.data.remote.PlaceName
import com.example.runtime.data.remote.ProfileData
import com.example.runtime.data.remote.ProfileUpdateRequest
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import com.example.runtime.data.remote.RecordRunRequest
import com.example.runtime.data.remote.RegisterRequest
import com.example.runtime.data.remote.RenameRouteRequest
import com.example.runtime.data.remote.RenamedRoute
import com.example.runtime.data.remote.ReviewRequest
import com.example.runtime.data.remote.RouteReview
import com.example.runtime.data.remote.GroupInvite
import com.example.runtime.data.remote.InvitableFriend
import com.example.runtime.data.remote.InviteRequest
import com.example.runtime.data.remote.JoinGroupRequest
import com.example.runtime.data.remote.FollowState
import com.example.runtime.data.remote.FollowUser
import com.example.runtime.data.remote.DeleteAccountRequest
import com.example.runtime.data.remote.ChangePasswordRequest
import com.example.runtime.data.remote.DeviceRequest
import com.example.runtime.data.remote.NotificationPage
import com.example.runtime.data.remote.ReadNotificationRequest
import com.example.runtime.data.remote.RateRunRequest
import com.example.runtime.data.remote.ChallengeSummary
import com.example.runtime.data.remote.GoalsRequest
import com.example.runtime.data.remote.GoalsResponse
import com.example.runtime.data.remote.RunHistoryItem
import com.example.runtime.data.remote.RunRating
import com.example.runtime.data.remote.WeatherBriefing
import com.example.runtime.data.remote.UnreadCount
import com.example.runtime.data.remote.UserProfile
import com.example.runtime.data.remote.RunPlan
import com.example.runtime.data.remote.RunPlanRequest
import com.example.runtime.data.remote.RunReport
import com.example.runtime.data.remote.LiveRunCoachRequest
import com.example.runtime.data.remote.LiveRunCoachResponse
import com.example.runtime.data.remote.RunningStyle
import com.example.runtime.data.remote.BlockState
import com.example.runtime.data.remote.BlockedUser
import com.example.runtime.data.remote.BoardComment
import com.example.runtime.data.remote.BoardPost
import com.example.runtime.data.remote.CommentRequest
import com.example.runtime.data.remote.CreateGroupRequest
import com.example.runtime.data.remote.CreateClubRequest
import com.example.runtime.data.remote.MeetupReview
import com.example.runtime.data.remote.RunningClub
import com.example.runtime.data.remote.PostRequest
import com.example.runtime.data.remote.ReportRequest
import com.example.runtime.data.remote.ReportResult
import com.example.runtime.data.remote.GroupMessage
import com.example.runtime.data.remote.RunRecord
import com.example.runtime.data.remote.RunningGroup
import com.example.runtime.data.remote.SendMessageRequest
import com.example.runtime.data.remote.SaveRouteRequest
import com.example.runtime.data.remote.SaveRouteResponse
import com.example.runtime.data.remote.SavedRoute
import com.example.runtime.data.remote.ShareRouteRequest
import com.example.runtime.data.remote.SharedRoute
import com.example.runtime.data.remote.FeedPage
import com.example.runtime.data.remote.KudosState
import com.example.runtime.data.remote.PrivacySettings

open class FakeApiService : ApiService {
    override suspend fun register(body: RegisterRequest): ApiResponse<AuthData> = unexpected()
    override suspend fun login(body: LoginRequest): ApiResponse<AuthData> = unexpected()
    override suspend fun nameAvailability(nickname: String): ApiResponse<NameAvailability> = unexpected()
    override suspend fun googleLogin(body: GoogleLoginRequest): ApiResponse<AuthData> = unexpected()
    override suspend fun logout(authorization: String): ApiResponse<Unit> = unexpected()
    override suspend fun requestPasswordReset(body: PasswordResetRequest): ApiResponse<Unit> = unexpected()
    override suspend fun confirmPasswordReset(body: PasswordResetConfirmRequest): ApiResponse<Unit> = unexpected()
    override suspend fun myProfile(): ApiResponse<ProfileData> = unexpected()
    override suspend fun updateProfile(body: ProfileUpdateRequest): ApiResponse<ProfileData> = unexpected()
    override suspend fun uploadAvatar(avatar: MultipartBody.Part): ApiResponse<ProfileData> = unexpected()
    override suspend fun deleteAvatar(): ApiResponse<ProfileData> = unexpected()
    override suspend fun updateActivitySummaryVisibility(body: ActivitySummaryVisibilityRequest): ApiResponse<ProfileData> = unexpected()
    override suspend fun myActivitySummary(timeZone: String): ApiResponse<ActivitySummary> = unexpected()
    override suspend fun download(url: String): ResponseBody = unexpected()
    override suspend fun generateRoute(body: GenerateRouteRequest): ApiResponse<GeneratedRouteData> = unexpected()
    override suspend fun getElevations(body: ElevationLookupRequest): ApiResponse<ElevationData> = unexpected()
    override suspend fun savedRoutes(): List<SavedRoute> = unexpected()
    override suspend fun saveRoute(body: SaveRouteRequest): SaveRouteResponse = unexpected()
    override suspend fun savedRoute(routeId: Int): ApiResponse<SavedRoute> = unexpected()
    override suspend fun renameSavedRoute(routeId: Int, body: RenameRouteRequest): ApiResponse<RenamedRoute> = unexpected()
    override suspend fun deleteSavedRoute(routeId: Int): ApiResponse<Unit> = unexpected()
    override suspend fun weather(latitude: Double, longitude: Double): ApiResponse<WeatherBriefing> = unexpected()
    override suspend fun challenges(timeZone: String): ApiResponse<ChallengeSummary> = unexpected()
    override suspend fun updateGoals(body: GoalsRequest): ApiResponse<GoalsResponse> = unexpected()
    override suspend fun searchPlaces(query: String, language: String): ApiResponse<List<Place>> = unexpected()
    override suspend fun reversePlace(latitude: Double, longitude: Double, language: String): ApiResponse<Place> = unexpected()
    override suspend fun translatePlace(name: String, address: String, language: String): ApiResponse<PlaceName> = unexpected()
    override suspend fun recordRun(body: RecordRunRequest): ApiResponse<RunRecord> = unexpected()
    override suspend fun runs(): ApiResponse<List<RunHistoryItem>> = unexpected()
    override suspend fun planRun(body: RunPlanRequest): ApiResponse<RunPlan> = unexpected()
    override suspend fun runReport(runId: Int): ApiResponse<RunReport> = unexpected()
    override suspend fun createRouteLink(body: RouteLinkRequest): ApiResponse<RouteLinkCreated> = unexpected()
    override suspend fun routeLink(token: String): ApiResponse<RouteLinkData> = unexpected()
    override suspend fun runReports(): ApiResponse<List<ReportArchiveItem>> = unexpected()
    override suspend fun liveRunCoaching(body: LiveRunCoachRequest): ApiResponse<LiveRunCoachResponse> = unexpected()
    override suspend fun runningStyle(): ApiResponse<RunningStyle> = unexpected()
    override suspend fun deleteAccount(body: DeleteAccountRequest): ApiResponse<Unit> = unexpected()
    override suspend fun changePassword(body: ChangePasswordRequest): ApiResponse<ProfileData> = unexpected()
    override suspend fun notifications(): ApiResponse<NotificationPage> = unexpected()
    override suspend fun readNotifications(body: ReadNotificationRequest): ApiResponse<UnreadCount> = unexpected()
    override suspend fun notificationSettings(): ApiResponse<Map<String, Boolean>> = unexpected()
    override suspend fun updateNotificationSettings(body: Map<String, Boolean>): ApiResponse<Map<String, Boolean>> = unexpected()
    override suspend fun registerDevice(body: DeviceRequest): ApiResponse<Unit> = unexpected()
    override suspend fun unregisterDevice(body: DeviceRequest): ApiResponse<Unit> = unexpected()
    override suspend fun updateRunningStyle(body: RunningStyle): ApiResponse<RunningStyle> = unexpected()
    override suspend fun sharedRoutes(sort: String, filter: String?, latitude: Double?, longitude: Double?, query: String?): ApiResponse<List<SharedRoute>> = unexpected()
    override suspend fun rateRun(runId: Int, body: RateRunRequest): ApiResponse<RunRating> = unexpected()
    override suspend fun userProfile(username: String, timeZone: String?): ApiResponse<UserProfile> = unexpected()
    override suspend fun follow(username: String): ApiResponse<FollowState> = unexpected()
    override suspend fun unfollow(username: String): ApiResponse<FollowState> = unexpected()
    override suspend fun block(username: String): ApiResponse<BlockState> = unexpected()
    override suspend fun unblock(username: String): ApiResponse<BlockState> = unexpected()
    override suspend fun blockedUsers(): ApiResponse<List<BlockedUser>> = unexpected()
    override suspend fun anonymousBlocks(): ApiResponse<List<AnonymousBlock>> = unexpected()
    override suspend fun unblockAnonymous(blockId: Int): ApiResponse<List<AnonymousBlock>> = unexpected()
    override suspend fun blockPostAuthor(postId: Int): ApiResponse<Unit> = unexpected()
    override suspend fun blockCommentAuthor(commentId: Int): ApiResponse<Unit> = unexpected()
    override suspend fun followers(username: String): ApiResponse<List<FollowUser>> = unexpected()
    override suspend fun following(username: String): ApiResponse<List<FollowUser>> = unexpected()
    override suspend fun sharedRoute(sharedRouteId: Int): ApiResponse<SharedRoute> = unexpected()
    override suspend fun shareRoute(body: ShareRouteRequest): ApiResponse<SharedRoute> = unexpected()
    override suspend fun deleteSharedRoute(sharedRouteId: Int): ApiResponse<Unit> = unexpected()
    override suspend fun reviews(sharedRouteId: Int): ApiResponse<List<RouteReview>> = unexpected()
    override suspend fun leaderboard(sharedRouteId: Int): ApiResponse<CourseLeaderboard> = unexpected()
    override suspend fun createReview(sharedRouteId: Int, body: ReviewRequest): ApiResponse<RouteReview> = unexpected()
    override suspend fun updateReview(reviewId: Int, body: ReviewRequest): ApiResponse<RouteReview> = unexpected()
    override suspend fun deleteReview(reviewId: Int): ApiResponse<Unit> = unexpected()

    override suspend fun groups(filter: String, latitude: Double?, longitude: Double?, radiusKm: Double?, query: String?): ApiResponse<List<RunningGroup>> = unexpected()
    override suspend fun group(groupId: Int): ApiResponse<RunningGroup> = unexpected()
    override suspend fun createGroup(body: CreateGroupRequest): ApiResponse<RunningGroup> = unexpected()
    override suspend fun deleteGroup(groupId: Int): ApiResponse<Unit> = unexpected()
    override suspend fun joinGroup(groupId: Int, body: JoinGroupRequest): ApiResponse<RunningGroup> = unexpected()
    override suspend fun invitableFriends(groupId: Int): ApiResponse<List<InvitableFriend>> = unexpected()
    override suspend fun inviteFriend(groupId: Int, body: InviteRequest): ApiResponse<GroupInvite> = unexpected()
    override suspend fun myInvites(): ApiResponse<List<GroupInvite>> = unexpected()
    override suspend fun declineInvite(inviteId: Int): ApiResponse<Unit> = unexpected()
    override suspend fun leaveGroup(groupId: Int): ApiResponse<RunningGroup> = unexpected()
    override suspend fun groupMessages(groupId: Int, after: Int?): ApiResponse<List<GroupMessage>> = unexpected()
    override suspend fun sendGroupMessage(groupId: Int, body: SendMessageRequest): ApiResponse<GroupMessage> = unexpected()
    override suspend fun meetupReviews(groupId: Int): ApiResponse<List<MeetupReview>> = unexpected()
    override suspend fun createMeetupReview(groupId: Int, body: ReviewRequest): ApiResponse<MeetupReview> = unexpected()
    override suspend fun updateMeetupReview(reviewId: Int, body: ReviewRequest): ApiResponse<MeetupReview> = unexpected()
    override suspend fun deleteMeetupReview(reviewId: Int): ApiResponse<Unit> = unexpected()
    override suspend fun clubs(filter: String, query: String?): ApiResponse<List<RunningClub>> = unexpected()
    override suspend fun club(clubId: Int): ApiResponse<RunningClub> = unexpected()
    override suspend fun createClub(body: CreateClubRequest): ApiResponse<RunningClub> = unexpected()
    override suspend fun deleteClub(clubId: Int): ApiResponse<Unit> = unexpected()
    override suspend fun joinClub(clubId: Int): ApiResponse<RunningClub> = unexpected()
    override suspend fun leaveClub(clubId: Int): ApiResponse<RunningClub> = unexpected()
    override suspend fun clubReviews(clubId: Int): ApiResponse<List<MeetupReview>> = unexpected()
    override suspend fun posts(filter: String, query: String?): ApiResponse<List<BoardPost>> = unexpected()
    override suspend fun post(postId: Int): ApiResponse<BoardPost> = unexpected()
    override suspend fun createPost(body: PostRequest): ApiResponse<BoardPost> = unexpected()
    override suspend fun updatePost(postId: Int, body: PostRequest): ApiResponse<BoardPost> = unexpected()
    override suspend fun createPostWithPhotos(body: MultipartBody): ApiResponse<BoardPost> = unexpected()
    override suspend fun updatePostWithPhotos(postId: Int, body: MultipartBody): ApiResponse<BoardPost> = unexpected()
    override suspend fun deletePost(postId: Int): ApiResponse<Unit> = unexpected()
    override suspend fun likePost(postId: Int): ApiResponse<BoardPost> = unexpected()
    override suspend fun unlikePost(postId: Int): ApiResponse<BoardPost> = unexpected()
    override suspend fun scrapPost(postId: Int): ApiResponse<BoardPost> = unexpected()
    override suspend fun unscrapPost(postId: Int): ApiResponse<BoardPost> = unexpected()
    override suspend fun reportPost(postId: Int, body: ReportRequest): ApiResponse<ReportResult> = unexpected()
    override suspend fun addComment(postId: Int, body: CommentRequest): ApiResponse<List<BoardComment>> = unexpected()
    override suspend fun deleteComment(commentId: Int): ApiResponse<List<BoardComment>> = unexpected()
    override suspend fun reportComment(commentId: Int, body: ReportRequest): ApiResponse<ReportResult> = unexpected()
    override suspend fun friendsFeed(before: Int?, limit: Int?): ApiResponse<FeedPage> = unexpected()
    override suspend fun giveKudos(runId: Int): ApiResponse<KudosState> = unexpected()
    override suspend fun removeKudos(runId: Int): ApiResponse<KudosState> = unexpected()
    override suspend fun kudosUsers(runId: Int): ApiResponse<List<FollowUser>> = unexpected()
    override suspend fun privacySettings(): ApiResponse<PrivacySettings> = unexpected()
    override suspend fun updatePrivacySettings(body: PrivacySettings): ApiResponse<PrivacySettings> = unexpected()

    private fun unexpected(): Nothing = throw AssertionError("Unexpected API call")
}
