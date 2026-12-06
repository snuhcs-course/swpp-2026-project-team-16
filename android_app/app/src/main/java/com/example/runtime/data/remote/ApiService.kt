package com.example.runtime.data.remote

import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface TelemetryApiService {
    @POST("api/v1/telemetry/events/")
    suspend fun sendTelemetry(@Body body: TelemetryBatchRequest): TelemetryAccepted
}

interface ApiService {

    @POST("api/v1/auth/register/")
    suspend fun register(@Body body: RegisterRequest): ApiResponse<AuthData>

    @GET("api/v1/auth/availability/")
    suspend fun nameAvailability(@Query("nickname") nickname: String): ApiResponse<NameAvailability>

    @POST("api/v1/auth/login/")
    suspend fun login(@Body body: LoginRequest): ApiResponse<AuthData>

    @POST("api/v1/auth/google/")
    suspend fun googleLogin(@Body body: GoogleLoginRequest): ApiResponse<AuthData>

    @POST("api/v1/auth/logout/")
    suspend fun logout(@Header("Authorization") authorization: String): ApiResponse<Unit>

    @POST("api/v1/auth/password-reset/")
    suspend fun requestPasswordReset(@Body body: PasswordResetRequest): ApiResponse<Unit>

    @POST("api/v1/auth/password-reset/confirm/")
    suspend fun confirmPasswordReset(@Body body: PasswordResetConfirmRequest): ApiResponse<Unit>

    @GET("api/v1/users/my_profile/")
    suspend fun myProfile(): ApiResponse<ProfileData>

    @PATCH("api/v1/users/my_profile/")
    suspend fun updateProfile(@Body body: ProfileUpdateRequest): ApiResponse<ProfileData>

    @PATCH("api/v1/users/my_profile/")
    suspend fun updateActivitySummaryVisibility(@Body body: ActivitySummaryVisibilityRequest): ApiResponse<ProfileData>

    @GET("api/v1/users/my_profile/activity_summary/")
    suspend fun myActivitySummary(@Query("tz") timeZone: String): ApiResponse<ActivitySummary>

    @Multipart
    @PUT("api/v1/users/my_profile/avatar/")
    suspend fun uploadAvatar(@Part avatar: MultipartBody.Part): ApiResponse<ProfileData>

    @DELETE("api/v1/users/my_profile/avatar/")
    suspend fun deleteAvatar(): ApiResponse<ProfileData>

    @GET
    suspend fun download(@Url url: String): ResponseBody

    @POST("api/v1/routes/generate/")
    suspend fun generateRoute(@Body body: GenerateRouteRequest): ApiResponse<GeneratedRouteData>

    @POST("api/v1/elevations/")
    suspend fun getElevations(@Body body: ElevationLookupRequest): ApiResponse<ElevationData>

    @GET("api/v1/routes/saved/")
    suspend fun savedRoutes(): List<SavedRoute>

    @POST("api/v1/routes/saved/")
    suspend fun saveRoute(@Body body: SaveRouteRequest): SaveRouteResponse

    @POST("api/v1/routes/links/")
    suspend fun createRouteLink(@Body body: RouteLinkRequest): ApiResponse<RouteLinkCreated>

    @GET("api/v1/routes/links/{token}/")
    suspend fun routeLink(@Path("token") token: String): ApiResponse<RouteLinkData>

    @GET("api/v1/routes/saved/{routeId}/")
    suspend fun savedRoute(@Path("routeId") routeId: Int): ApiResponse<SavedRoute>

    @PATCH("api/v1/routes/saved/{routeId}/")
    suspend fun renameSavedRoute(@Path("routeId") routeId: Int, @Body body: RenameRouteRequest): ApiResponse<RenamedRoute>

    @DELETE("api/v1/routes/saved/{routeId}/")
    suspend fun deleteSavedRoute(@Path("routeId") routeId: Int): ApiResponse<Unit>

    @GET("api/v1/challenges/")
    suspend fun challenges(@Query("tz") timeZone: String): ApiResponse<ChallengeSummary>

    @PUT("api/v1/challenges/goals/")
    suspend fun updateGoals(@Body body: GoalsRequest): ApiResponse<GoalsResponse>

    @GET("api/v1/weather/")
    suspend fun weather(@Query("lat") latitude: Double, @Query("lng") longitude: Double): ApiResponse<WeatherBriefing>

    @GET("api/v1/places/search/")
    suspend fun searchPlaces(@Query("q") query: String, @Query("language") language: String): ApiResponse<List<Place>>

    @GET("api/v1/places/translate/")
    suspend fun translatePlace(
        @Query("name") name: String,
        @Query("address") address: String,
        @Query("language") language: String,
    ): ApiResponse<PlaceName>

    @GET("api/v1/places/reverse/")
    suspend fun reversePlace(
        @Query("lat") latitude: Double,
        @Query("lng") longitude: Double,
        @Query("language") language: String,
    ): ApiResponse<Place>

    @POST("api/v1/runs/")
    suspend fun recordRun(@Body body: RecordRunRequest): ApiResponse<RunRecord>

    @GET("api/v1/runs/")
    suspend fun runs(): ApiResponse<List<RunHistoryItem>>

    @POST("api/v1/runs/plan/")
    suspend fun planRun(@Body body: RunPlanRequest): ApiResponse<RunPlan>

    @POST("api/v1/runs/live-coaching/")
    suspend fun liveRunCoaching(@Body body: LiveRunCoachRequest): ApiResponse<LiveRunCoachResponse>

    @GET("api/v1/runs/{runId}/report/")
    suspend fun runReport(@Path("runId") runId: Int): ApiResponse<RunReport>

    @GET("api/v1/runs/reports/")
    suspend fun runReports(): ApiResponse<List<ReportArchiveItem>>

    @POST("api/v1/users/my_profile/password/")
    suspend fun changePassword(@Body body: ChangePasswordRequest): ApiResponse<ProfileData>

    @HTTP(method = "DELETE", path = "api/v1/users/my_profile/", hasBody = true)
    suspend fun deleteAccount(@Body body: DeleteAccountRequest): ApiResponse<Unit>

    @GET("api/v1/notifications/")
    suspend fun notifications(): ApiResponse<NotificationPage>

    @POST("api/v1/notifications/read/")
    suspend fun readNotifications(@Body body: ReadNotificationRequest): ApiResponse<UnreadCount>

    @GET("api/v1/users/my_profile/notification_settings/")
    suspend fun notificationSettings(): ApiResponse<Map<String, Boolean>>

    @PUT("api/v1/users/my_profile/notification_settings/")
    suspend fun updateNotificationSettings(@Body body: Map<String, Boolean>): ApiResponse<Map<String, Boolean>>

    @POST("api/v1/devices/")
    suspend fun registerDevice(@Body body: DeviceRequest): ApiResponse<Unit>

    @HTTP(method = "DELETE", path = "api/v1/devices/", hasBody = true)
    suspend fun unregisterDevice(@Body body: DeviceRequest): ApiResponse<Unit>

    @GET("api/v1/users/my_profile/running_style/")
    suspend fun runningStyle(): ApiResponse<RunningStyle>

    @PUT("api/v1/users/my_profile/running_style/")
    suspend fun updateRunningStyle(@Body body: RunningStyle): ApiResponse<RunningStyle>

    @GET("api/v1/community/routes/")
    suspend fun sharedRoutes(
        @Query("sort") sort: String,
        @Query("filter") filter: String? = null,
        @Query("lat") latitude: Double? = null,
        @Query("lng") longitude: Double? = null,
        @Query("q") query: String? = null,
    ): ApiResponse<List<SharedRoute>>

    @PATCH("api/v1/runs/{runId}/")
    suspend fun rateRun(@Path("runId") runId: Int, @Body body: RateRunRequest): ApiResponse<RunRating>

    @GET("api/v1/users/{username}/profile/")
    suspend fun userProfile(@Path("username") username: String, @Query("tz") timeZone: String?): ApiResponse<UserProfile>

    @POST("api/v1/users/{username}/follow/")
    suspend fun follow(@Path("username") username: String): ApiResponse<FollowState>

    @DELETE("api/v1/users/{username}/follow/")
    suspend fun unfollow(@Path("username") username: String): ApiResponse<FollowState>

    @POST("api/v1/users/{username}/block/")
    suspend fun block(@Path("username") username: String): ApiResponse<BlockState>

    @DELETE("api/v1/users/{username}/block/")
    suspend fun unblock(@Path("username") username: String): ApiResponse<BlockState>

    @GET("api/v1/users/my_profile/blocks/")
    suspend fun blockedUsers(): ApiResponse<List<BlockedUser>>

    @GET("api/v1/users/my_profile/anonymous_blocks/")
    suspend fun anonymousBlocks(): ApiResponse<List<AnonymousBlock>>

    @DELETE("api/v1/users/my_profile/anonymous_blocks/{blockId}/")
    suspend fun unblockAnonymous(@Path("blockId") blockId: Int): ApiResponse<List<AnonymousBlock>>

    @POST("api/v1/board/posts/{postId}/block_author/")
    suspend fun blockPostAuthor(@Path("postId") postId: Int): ApiResponse<Unit>

    @POST("api/v1/board/comments/{commentId}/block_author/")
    suspend fun blockCommentAuthor(@Path("commentId") commentId: Int): ApiResponse<Unit>

    @GET("api/v1/users/{username}/followers/")
    suspend fun followers(@Path("username") username: String): ApiResponse<List<FollowUser>>

    @GET("api/v1/users/{username}/following/")
    suspend fun following(@Path("username") username: String): ApiResponse<List<FollowUser>>

    @GET("api/v1/community/routes/{sharedRouteId}/")
    suspend fun sharedRoute(@Path("sharedRouteId") sharedRouteId: Int): ApiResponse<SharedRoute>

    @POST("api/v1/community/routes/")
    suspend fun shareRoute(@Body body: ShareRouteRequest): ApiResponse<SharedRoute>

    @DELETE("api/v1/community/routes/{sharedRouteId}/")
    suspend fun deleteSharedRoute(@Path("sharedRouteId") sharedRouteId: Int): ApiResponse<Unit>

    @GET("api/v1/community/routes/{sharedRouteId}/reviews/")
    suspend fun reviews(@Path("sharedRouteId") sharedRouteId: Int): ApiResponse<List<RouteReview>>

    @GET("api/v1/community/routes/{sharedRouteId}/leaderboard/")
    suspend fun leaderboard(@Path("sharedRouteId") sharedRouteId: Int): ApiResponse<CourseLeaderboard>

    @POST("api/v1/community/routes/{sharedRouteId}/reviews/")
    suspend fun createReview(@Path("sharedRouteId") sharedRouteId: Int, @Body body: ReviewRequest): ApiResponse<RouteReview>

    @PATCH("api/v1/community/reviews/{reviewId}/")
    suspend fun updateReview(@Path("reviewId") reviewId: Int, @Body body: ReviewRequest): ApiResponse<RouteReview>

    @DELETE("api/v1/community/reviews/{reviewId}/")
    suspend fun deleteReview(@Path("reviewId") reviewId: Int): ApiResponse<Unit>

    @GET("api/v1/groups/")
    suspend fun groups(
        @Query("filter") filter: String,
        @Query("lat") latitude: Double? = null,
        @Query("lon") longitude: Double? = null,
        @Query("radius_km") radiusKm: Double? = null,
        @Query("q") query: String? = null,
    ): ApiResponse<List<RunningGroup>>

    @GET("api/v1/groups/{groupId}/")
    suspend fun group(@Path("groupId") groupId: Int): ApiResponse<RunningGroup>

    @POST("api/v1/groups/")
    suspend fun createGroup(@Body body: CreateGroupRequest): ApiResponse<RunningGroup>

    @DELETE("api/v1/groups/{groupId}/")
    suspend fun deleteGroup(@Path("groupId") groupId: Int): ApiResponse<Unit>

    @POST("api/v1/groups/{groupId}/membership/")
    suspend fun joinGroup(@Path("groupId") groupId: Int, @Body body: JoinGroupRequest): ApiResponse<RunningGroup>

    @DELETE("api/v1/groups/{groupId}/membership/")
    suspend fun leaveGroup(@Path("groupId") groupId: Int): ApiResponse<RunningGroup>

    @GET("api/v1/groups/{groupId}/invites/")
    suspend fun invitableFriends(@Path("groupId") groupId: Int): ApiResponse<List<InvitableFriend>>

    @POST("api/v1/groups/{groupId}/invites/")
    suspend fun inviteFriend(@Path("groupId") groupId: Int, @Body body: InviteRequest): ApiResponse<GroupInvite>

    @GET("api/v1/invites/")
    suspend fun myInvites(): ApiResponse<List<GroupInvite>>

    @DELETE("api/v1/invites/{inviteId}/")
    suspend fun declineInvite(@Path("inviteId") inviteId: Int): ApiResponse<Unit>

    @GET("api/v1/groups/{groupId}/messages/")
    suspend fun groupMessages(@Path("groupId") groupId: Int, @Query("after") after: Int? = null): ApiResponse<List<GroupMessage>>

    @POST("api/v1/groups/{groupId}/messages/")
    suspend fun sendGroupMessage(@Path("groupId") groupId: Int, @Body body: SendMessageRequest): ApiResponse<GroupMessage>

    @GET("api/v1/groups/{groupId}/reviews/")
    suspend fun meetupReviews(@Path("groupId") groupId: Int): ApiResponse<List<MeetupReview>>

    @POST("api/v1/groups/{groupId}/reviews/")
    suspend fun createMeetupReview(@Path("groupId") groupId: Int, @Body body: ReviewRequest): ApiResponse<MeetupReview>

    @PATCH("api/v1/group_reviews/{reviewId}/")
    suspend fun updateMeetupReview(@Path("reviewId") reviewId: Int, @Body body: ReviewRequest): ApiResponse<MeetupReview>

    @DELETE("api/v1/group_reviews/{reviewId}/")
    suspend fun deleteMeetupReview(@Path("reviewId") reviewId: Int): ApiResponse<Unit>

    @GET("api/v1/clubs/")
    suspend fun clubs(@Query("filter") filter: String, @Query("q") query: String? = null): ApiResponse<List<RunningClub>>

    @GET("api/v1/clubs/{clubId}/")
    suspend fun club(@Path("clubId") clubId: Int): ApiResponse<RunningClub>

    @POST("api/v1/clubs/")
    suspend fun createClub(@Body body: CreateClubRequest): ApiResponse<RunningClub>

    @DELETE("api/v1/clubs/{clubId}/")
    suspend fun deleteClub(@Path("clubId") clubId: Int): ApiResponse<Unit>

    @POST("api/v1/clubs/{clubId}/membership/")
    suspend fun joinClub(@Path("clubId") clubId: Int): ApiResponse<RunningClub>

    @DELETE("api/v1/clubs/{clubId}/membership/")
    suspend fun leaveClub(@Path("clubId") clubId: Int): ApiResponse<RunningClub>

    @GET("api/v1/clubs/{clubId}/reviews/")
    suspend fun clubReviews(@Path("clubId") clubId: Int): ApiResponse<List<MeetupReview>>

    @GET("api/v1/board/posts/")
    suspend fun posts(@Query("filter") filter: String, @Query("q") query: String? = null): ApiResponse<List<BoardPost>>

    @GET("api/v1/board/posts/{postId}/")
    suspend fun post(@Path("postId") postId: Int): ApiResponse<BoardPost>

    @POST("api/v1/board/posts/")
    suspend fun createPost(@Body body: PostRequest): ApiResponse<BoardPost>

    @PATCH("api/v1/board/posts/{postId}/")
    suspend fun updatePost(@Path("postId") postId: Int, @Body body: PostRequest): ApiResponse<BoardPost>

    @POST("api/v1/board/posts/")
    suspend fun createPostWithPhotos(@Body body: MultipartBody): ApiResponse<BoardPost>

    @PATCH("api/v1/board/posts/{postId}/")
    suspend fun updatePostWithPhotos(@Path("postId") postId: Int, @Body body: MultipartBody): ApiResponse<BoardPost>

    @DELETE("api/v1/board/posts/{postId}/")
    suspend fun deletePost(@Path("postId") postId: Int): ApiResponse<Unit>

    @POST("api/v1/board/posts/{postId}/like/")
    suspend fun likePost(@Path("postId") postId: Int): ApiResponse<BoardPost>

    @DELETE("api/v1/board/posts/{postId}/like/")
    suspend fun unlikePost(@Path("postId") postId: Int): ApiResponse<BoardPost>

    @POST("api/v1/board/posts/{postId}/scrap/")
    suspend fun scrapPost(@Path("postId") postId: Int): ApiResponse<BoardPost>

    @DELETE("api/v1/board/posts/{postId}/scrap/")
    suspend fun unscrapPost(@Path("postId") postId: Int): ApiResponse<BoardPost>

    @POST("api/v1/board/posts/{postId}/report/")
    suspend fun reportPost(@Path("postId") postId: Int, @Body body: ReportRequest): ApiResponse<ReportResult>

    @POST("api/v1/board/posts/{postId}/comments/")
    suspend fun addComment(@Path("postId") postId: Int, @Body body: CommentRequest): ApiResponse<List<BoardComment>>

    @DELETE("api/v1/board/comments/{commentId}/")
    suspend fun deleteComment(@Path("commentId") commentId: Int): ApiResponse<List<BoardComment>>

    @POST("api/v1/board/comments/{commentId}/report/")
    suspend fun reportComment(@Path("commentId") commentId: Int, @Body body: ReportRequest): ApiResponse<ReportResult>

    @GET("api/v1/feed/")
    suspend fun friendsFeed(@Query("before") before: Int? = null, @Query("limit") limit: Int? = null): ApiResponse<FeedPage>

    @POST("api/v1/runs/{runId}/kudos/")
    suspend fun giveKudos(@Path("runId") runId: Int): ApiResponse<KudosState>

    @DELETE("api/v1/runs/{runId}/kudos/")
    suspend fun removeKudos(@Path("runId") runId: Int): ApiResponse<KudosState>

    @GET("api/v1/runs/{runId}/kudos/")
    suspend fun kudosUsers(@Path("runId") runId: Int): ApiResponse<List<FollowUser>>

    @GET("api/v1/users/my_profile/privacy/")
    suspend fun privacySettings(): ApiResponse<PrivacySettings>

    @PUT("api/v1/users/my_profile/privacy/")
    suspend fun updatePrivacySettings(@Body body: PrivacySettings): ApiResponse<PrivacySettings>
}
