package com.example.runtime

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.example.runtime.ui.common.asString
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.runtime.data.remote.SessionEvents
import com.example.runtime.ui.auth.AuthViewModel
import com.example.runtime.ui.auth.LoginPromptDialog
import com.example.runtime.ui.auth.LoginScreen
import com.example.runtime.ui.auth.PasswordResetScreen
import com.example.runtime.ui.auth.SignUpScreen
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.profile.BlockConfirmDialog
import com.example.runtime.ui.profile.BlockRequest
import com.example.runtime.ui.profile.BlockViewModel
import com.example.runtime.ui.common.LocalAnimatedVisibilityScope
import com.example.runtime.ui.common.LocalSharedTransitionScope
import com.example.runtime.ui.common.AppMessages
import com.example.runtime.ui.common.LocalAppMessages
import com.example.runtime.ui.community.CommunityScreen
import com.example.runtime.ui.community.CommunityViewModel
import com.example.runtime.ui.community.RunShareAction
import com.example.runtime.ui.community.SharedRouteDetailScreen
import com.example.runtime.ui.mypage.GuestMyPageScreen
import com.example.runtime.ui.mypage.MyPageScreen
import com.example.runtime.ui.mypage.MyPageViewModel
import com.example.runtime.ui.board.BoardViewModel
import com.example.runtime.ui.board.PostDetailScreen
import com.example.runtime.ui.board.PostEditorScreen
import com.example.runtime.ui.club.ClubDetailScreen
import com.example.runtime.ui.club.ClubsViewModel
import com.example.runtime.ui.club.CreateClubScreen
import com.example.runtime.ui.group.CreateGroupScreen
import com.example.runtime.ui.group.GroupClubChoice
import com.example.runtime.ui.group.GroupChatScreen
import com.example.runtime.ui.group.GroupDetailScreen
import com.example.runtime.ui.group.GroupRouteChoice
import com.example.runtime.ui.group.GroupsViewModel
import com.example.runtime.ui.mypage.SavedRouteDetailScreen
import com.example.runtime.ui.route.GeneratingScreen
import com.example.runtime.ui.route.RouteInputScreen
import com.example.runtime.ui.route.RunNavigationScreen
import com.example.runtime.ui.route.RunReportScreen
import com.example.runtime.ui.mypage.RunningStyleScreen
import com.example.runtime.ui.profile.AnonymousBlocksScreen
import com.example.runtime.ui.profile.BlockedUsersScreen
import com.example.runtime.ui.mypage.ArchivedReportScreen
import com.example.runtime.ui.mypage.ReportArchiveScreen
import com.example.runtime.ui.mypage.ReportArchiveViewModel
import com.example.runtime.ui.profile.BlockedUsersViewModel
import com.example.runtime.ui.profile.UserProfileScreen
import com.example.runtime.ui.community.FeedViewModel
import com.example.runtime.ui.notifications.PrivacyViewModel
import com.example.runtime.data.push.NotificationNavigation
import com.example.runtime.data.share.ShareLinkNavigation
import com.example.runtime.data.share.ShareLinks
import com.example.runtime.widget.HomeWidgets
import com.example.runtime.data.share.ShareTarget
import com.example.runtime.data.push.NotificationTarget
import com.example.runtime.data.push.Push
import com.example.runtime.data.search.RecentSearchStorage
import com.example.runtime.data.telemetry.Telemetry
import com.example.runtime.ui.group.GroupInvitesScreen
import com.example.runtime.ui.calendar.CalendarScreen
import com.example.runtime.ui.calendar.CalendarViewModel
import com.example.runtime.ui.challenge.ChallengeScreen
import com.example.runtime.ui.challenge.ChallengeViewModel
import com.example.runtime.ui.calendar.WeatherCache
import com.example.runtime.ui.calendar.WeatherState
import com.example.runtime.ui.common.lastKnownLocation
import com.example.runtime.ui.notifications.NotificationsScreen
import com.example.runtime.ui.notifications.NotificationsViewModel
import com.example.runtime.ui.notifications.SettingsScreen
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.ui.platform.LocalContext
import com.example.runtime.ui.profile.UserProfileViewModel
import com.example.runtime.ui.profile.FollowListType
import com.example.runtime.ui.mypage.RunningStyleViewModel
import com.example.runtime.ui.route.LinkedRouteScreen
import com.example.runtime.ui.route.LinkedRouteViewModel
import com.example.runtime.ui.route.RouteResultScreen
import com.example.runtime.ui.route.RouteViewModel
import com.example.runtime.ui.route.RunTarget
import com.example.runtime.ui.route.RunOngoingBar
import com.example.runtime.data.run.PendingRuns
import com.example.runtime.data.run.RunStorage
import com.example.runtime.data.run.RunTrackingState
import com.example.runtime.ui.route.RunViewModel
import com.example.runtime.data.run.RunTrackingService
import com.example.runtime.ui.splash.SplashScreen
import com.example.runtime.ui.theme.RunTimeTheme
import com.example.runtime.ui.theme.ThemeMode
import com.example.runtime.ui.theme.ThemeStorage
import com.example.runtime.ui.theme.isDark

class MainActivity : ComponentActivity() {

    private val requestLocalNetwork =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        NotificationNavigation.fromIntent(intent)?.let(NotificationNavigation::open)
        ShareLinks.fromIntent(intent)?.let(ShareLinkNavigation::open)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestLocalNetworkIfNeeded()
        NotificationNavigation.fromIntent(intent)?.let(NotificationNavigation::open)
        ShareLinks.fromIntent(intent)?.let(ShareLinkNavigation::open)
        val themeStorage = ThemeStorage(applicationContext)
        setContent {
            val themeMode by themeStorage.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
            val dark = themeMode.isDark()
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            RunTimeTheme(themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    RunTimeApp()
                }
            }
        }
    }

    private fun requestLocalNetworkIfNeeded() {
        if (!BuildConfig.DEBUG || Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return
        val permission = Manifest.permission.ACCESS_LOCAL_NETWORK
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            requestLocalNetwork.launch(permission)
        }
    }
}

// 1. Main Navigation & Screen Manager
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun RunTimeApp() {
    var currentScreen by rememberSaveable { mutableStateOf("splash") }
    val authViewModel: AuthViewModel = viewModel()
    val routeViewModel: RouteViewModel = viewModel()
    val myPageViewModel: MyPageViewModel = viewModel()
    val runViewModel: RunViewModel = viewModel()
    val appContext = LocalContext.current.applicationContext
    remember(runViewModel) {
        runViewModel.speakCue = { messageId, distanceMeters ->
            RunTrackingService.speakNavigationCue(appContext, messageId, distanceMeters)
        }
        runViewModel.speakCoachCue = { message ->
            RunTrackingService.speakNavigationText(appContext, message)
        }
        runViewModel.stopTracking = {
            appContext.startService(
                Intent(appContext, RunTrackingService::class.java).setAction(RunTrackingService.ACTION_STOP)
            )
        }
    }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, runViewModel) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) runViewModel.saveSnapshot()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) HomeWidgets.requestRefresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val runningStyleViewModel: RunningStyleViewModel = viewModel()
    val userProfileViewModel: UserProfileViewModel = viewModel()
    val blockedUsersViewModel: BlockedUsersViewModel = viewModel()
    val blockViewModel: BlockViewModel = viewModel()
    var pendingBlock by remember { mutableStateOf<PendingBlock?>(null) }
    var blockLoginReturn by rememberSaveable { mutableStateOf("community") }
    val reportArchiveViewModel: ReportArchiveViewModel = viewModel()
    val linkedRouteViewModel: LinkedRouteViewModel = viewModel()
    var linkedRouteReturnScreen by rememberSaveable { mutableStateOf("route_input") }
    val profileStack = remember { mutableStateListOf<String>() }
    var pendingFollowList by remember { mutableStateOf<FollowListType?>(null) }
    var profileReturnScreen by rememberSaveable { mutableStateOf("community") }
    var groupReturnScreen by rememberSaveable { mutableStateOf("community") }
    var postReturnScreen by rememberSaveable { mutableStateOf("community") }
    var invitesReturnScreen by rememberSaveable { mutableStateOf("community") }
    val communityViewModel: CommunityViewModel = viewModel()
    val groupsViewModel: GroupsViewModel = viewModel()
    val clubsViewModel: ClubsViewModel = viewModel()
    var selectedClubId by rememberSaveable { mutableStateOf<Int?>(null) }
    var clubReturnScreen by rememberSaveable { mutableStateOf("community") }
    var groupClubChoice by remember { mutableStateOf<GroupClubChoice?>(null) }
    val boardViewModel: BoardViewModel = viewModel()
    val feedViewModel: FeedViewModel = viewModel()
    val privacyViewModel: PrivacyViewModel = viewModel()
    var selectedRouteId by rememberSaveable { mutableStateOf<Int?>(null) }
    var selectedSharedRouteId by rememberSaveable { mutableStateOf<Int?>(null) }
    var sharedDetailReturnScreen by rememberSaveable { mutableStateOf("community") }
    var runReturnScreen by rememberSaveable { mutableStateOf("route_result") }
    var reportReturnScreen by rememberSaveable { mutableStateOf("report_archive") }
    var selectedGroupId by rememberSaveable { mutableStateOf<Int?>(null) }
    var groupRouteChoice by remember { mutableStateOf<GroupRouteChoice?>(null) }
    var groupCreateReturnScreen by rememberSaveable { mutableStateOf("community") }
    var selectedPostId by rememberSaveable { mutableStateOf<Int?>(null) }
    var editingPostId by rememberSaveable { mutableStateOf<Int?>(null) }
    val groupCreatedMessage = stringResource(R.string.group_created_message)
    val clubCreatedMessage = stringResource(R.string.club_created_message)
    var loginReturnScreen by rememberSaveable { mutableStateOf("route_input") }
    var saveAfterLogin by rememberSaveable { mutableStateOf(false) }
    var loginPrompt by rememberSaveable { mutableStateOf<String?>(null) }
    var showTelemetryConsentPrompt by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val appScope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(currentScreen) {
        if (currentScreen == "route_input" && !Telemetry.hasShownConsentPrompt(context)) {
            Telemetry.markConsentPromptShown(context)
            showTelemetryConsentPrompt = true
        }
    }
    val notificationsViewModel: NotificationsViewModel = viewModel()
    val calendarViewModel: CalendarViewModel = viewModel()
    val challengeViewModel: ChallengeViewModel = viewModel()
    var notificationsReturnScreen by rememberSaveable { mutableStateOf("MyPage") }
    var settingsReturnScreen by rememberSaveable { mutableStateOf("MyPage") }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val pendingNotification by NotificationNavigation.target.collectAsState()
    val pendingShareLink by ShareLinkNavigation.target.collectAsState()

    fun clearUserState() {
        routeViewModel.reset()
        myPageViewModel.reset()
        groupsViewModel.reset()
        clubsViewModel.reset()
        boardViewModel.reset()
        communityViewModel.reset()
        feedViewModel.reset()
        privacyViewModel.reset()
        notificationsViewModel.reset()
        calendarViewModel.reset()
        challengeViewModel.reset()
        blockedUsersViewModel.reset()
        reportArchiveViewModel.reset()
        selectedRouteId = null
        RunStorage.pendingRuns.clear()
        RunStorage.snapshots.clear()
        appScope.launch { RecentSearchStorage(context.applicationContext).clearAll() }
    }

    val weatherCache = remember { WeatherCache(context) }
    LaunchedEffect(Unit) {
        weatherCache.load()?.let(calendarViewModel::showCachedWeather)
        val quick = context.lastKnownLocation()
        calendarViewModel.loadWeather(quick?.latitude, quick?.longitude)
    }
    LaunchedEffect(calendarViewModel.weather) {
        (calendarViewModel.weather as? WeatherState.Loaded)?.let(weatherCache::save)
    }

    LaunchedEffect(authViewModel.isLoggedIn) {
        HomeWidgets.requestRefresh()
        if (authViewModel.isLoggedIn) {
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            Push.register(context)
            PendingRuns.uploader.uploadAll()
        }
    }
    val appMessages = remember { AppMessages(snackbarHostState, appScope) }
    val sharedMessage = stringResource(R.string.route_shared_message)
    val accountDeletedMessage = stringResource(R.string.account_deleted_message)
    val appLanguage = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language
    val returnRouteError = runViewModel.returnRouteError?.asString()
    LaunchedEffect(returnRouteError) { returnRouteError?.let(appMessages::show) }
    val runMetrics by RunTrackingState.metrics.collectAsState()
    val isRunActive = runMetrics.isTracking && runViewModel.target != null && runViewModel.result == null
    val runInProgressMessage = stringResource(R.string.run_in_progress)

    fun openRun(target: RunTarget, returnTo: String) {
        if (runViewModel.start(target)) runReturnScreen = returnTo
        else appMessages.show(runInProgressMessage)
        currentScreen = "run_navigation"
    }

    fun openNotificationsFrom(screen: String): (() -> Unit)? =
        if (authViewModel.isLoggedIn) {
            {
                notificationsReturnScreen = screen
                currentScreen = "notifications"
            }
        } else null

    LaunchedEffect(Unit) {
        if (currentScreen != "splash" && !authViewModel.isLoggedIn) authViewModel.restoreSession {}
    }

    LaunchedEffect(authViewModel.isLoggedIn, currentScreen == "splash") {
        if (authViewModel.isLoggedIn && currentScreen != "splash") runViewModel.checkForInterruptedRun()
    }

    LaunchedEffect(currentScreen, authViewModel.isLoggedIn) {
        if (authViewModel.isLoggedIn && currentScreen in setOf("calendar", "community", "challenge")) {
            notificationsViewModel.load()
        }
    }

    fun openAuth(screen: String, returnTo: String, save: Boolean) {
        loginReturnScreen = returnTo
        saveAfterLogin = save
        authViewModel.clearError()
        currentScreen = screen
    }

    fun openUser(username: String) {
        if (currentScreen != "user_profile") {
            profileReturnScreen = currentScreen
            profileStack.clear()
        }
        if (profileStack.lastOrNull() != username) profileStack.add(username)
        currentScreen = "user_profile"
    }

    fun onBlockChanged(username: String, blocked: Boolean) {
        if (blocked) {
            groupsViewModel.hideMessagesFrom(username)
            groupsViewModel.hideReviewsFrom(username)
        }
        clubsViewModel.refresh()
        boardViewModel.refresh()
        communityViewModel.refresh()
        if (feedViewModel.hasLoaded) feedViewModel.refresh()
    }

    fun requestBlock(request: BlockRequest, onBlocked: () -> Unit) {
        if (!authViewModel.isLoggedIn) {
            blockLoginReturn = currentScreen
            loginPrompt = LOGIN_PROMPT_BLOCK
        } else {
            pendingBlock = PendingBlock(request, onBlocked)
        }
    }

    fun confirmBlock(block: PendingBlock) {
        pendingBlock = null
        blockViewModel.block(
            block.request,
            onBlocked = {
                when (val request = block.request) {
                    is BlockRequest.User -> {
                        appMessages.show(context.getString(R.string.user_blocked, request.username))
                        onBlockChanged(request.username, true)
                    }
                    else -> {
                        appMessages.show(context.getString(R.string.anonymous_blocked))
                        boardViewModel.refresh()
                    }
                }
                block.onBlocked()
            },
            onFailed = { error ->
                appMessages.show(
                    when (error) {
                        is UiText.Resource -> context.getString(error.id, *error.args.toTypedArray())
                        is UiText.Plain -> error.value
                    }
                )
            }
        )
    }

    fun closeUser() {
        profileStack.removeLastOrNull()
        if (profileStack.isEmpty()) currentScreen = profileReturnScreen
    }

    LaunchedEffect(pendingNotification, currentScreen, authViewModel.isLoggedIn) {
        val target = pendingNotification ?: return@LaunchedEffect
        if (currentScreen == "splash") return@LaunchedEffect
        if (target.kind == NotificationNavigation.KIND_RUN) {
            NotificationNavigation.consume()
            if (isRunActive) currentScreen = "run_navigation"
            return@LaunchedEffect
        }
        if (target.kind == NotificationNavigation.KIND_PLAN_RUN) {
            NotificationNavigation.consume()
            currentScreen = if (isRunActive) "run_navigation" else "route_input"
            return@LaunchedEffect
        }
        if (currentScreen in setOf("login", "signup", "password_reset") || !authViewModel.isLoggedIn) return@LaunchedEffect
        NotificationNavigation.consume()
        target.notificationId?.let { notificationsViewModel.markRead(it) }
        val from = currentScreen
        when (target.kind) {
            "follow" -> target.actor?.let(::openUser)
            "group_invite" -> {
                invitesReturnScreen = from
                currentScreen = "group_invites"
            }
            "group_join", "group_message", "group_reminder", "club_meetup", "group_weather" -> target.groupId?.let { groupId ->
                selectedGroupId = groupId
                groupReturnScreen = from
                currentScreen = if (target.kind == "group_message") "group_chat" else "group_detail"
            }
            "group_cancelled" -> if (from != "notifications") {
                notificationsReturnScreen = from
                currentScreen = "notifications"
            }
            "post_like", "post_comment" -> target.postId?.let { postId ->
                selectedPostId = postId
                postReturnScreen = from
                currentScreen = "post_detail"
            }
            "run_kudos" -> {
                myPageViewModel.selectedTab = 1
                currentScreen = "MyPage"
            }
            "route_review" -> target.sharedRouteId?.let { sharedRouteId ->
                selectedSharedRouteId = sharedRouteId
                sharedDetailReturnScreen = from
                currentScreen = "community_detail"
            }
            "weekly_report" -> {
                calendarViewModel.showLastWeek()
                currentScreen = "calendar"
            }
        }
    }

    LaunchedEffect(pendingShareLink, currentScreen) {
        val target = pendingShareLink ?: return@LaunchedEffect
        if (currentScreen == "splash") return@LaunchedEffect
        ShareLinkNavigation.consume()
        val from = currentScreen.takeUnless { it in LINK_RETURN_EXCLUDED } ?: "route_input"
        when (target) {
            is ShareTarget.Route -> {
                linkedRouteViewModel.open(target.token)
                if (currentScreen != "linked_route") linkedRouteReturnScreen = from
                currentScreen = "linked_route"
            }
            is ShareTarget.Community -> {
                selectedSharedRouteId = target.sharedRouteId
                if (currentScreen != "community_detail") sharedDetailReturnScreen = from
                currentScreen = "community_detail"
            }
        }
    }

    fun openCreateGroup(route: GroupRouteChoice?, returnTo: String, club: GroupClubChoice? = null) {
        groupRouteChoice = route
        groupClubChoice = club
        groupCreateReturnScreen = returnTo
        currentScreen = "group_create"
    }

    fun onAuthenticated() {
        myPageViewModel.reset()
        feedViewModel.reset()
        privacyViewModel.reset()
        groupsViewModel.reset()
        val showingClubs = clubsViewModel.showingClubs
        clubsViewModel.reset()
        clubsViewModel.showingClubs = showingClubs
        boardViewModel.reset()
        currentScreen = loginReturnScreen
        if (saveAfterLogin) {
            saveAfterLogin = false
            routeViewModel.save()
        }
    }

    LaunchedEffect(Unit) {
        SessionEvents.expired.collect {
            if (currentScreen in setOf("splash", "login", "signup", "password_reset")) return@collect
            authViewModel.onSessionExpired {
                routeViewModel.reset()
                myPageViewModel.reset()
                groupsViewModel.reset()
                clubsViewModel.reset()
                boardViewModel.reset()
                communityViewModel.reset()
                feedViewModel.reset()
                privacyViewModel.reset()
                selectedRouteId = null
                loginReturnScreen = "route_input"
                saveAfterLogin = false
                currentScreen = "login"
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                if (isRunActive && currentScreen != "run_navigation" && currentScreen != "splash") {
                    RunOngoingBar(
                        metrics = runMetrics,
                        onClick = { currentScreen = "run_navigation" }
                    )
                }
                // Splash(화면2) 랑  Generating(화면5) 빼고 아래 메뉴바 표시
                AnimatedVisibility(
                    visible = currentScreen !in setOf("splash", "generating", "login", "signup", "password_reset", "run_navigation", "group_chat", "group_create", "club_create", "post_detail", "post_editor"),
                    enter = slideInVertically(tween(SCREEN_FADE_IN_MS)) { it },
                    exit = if (currentScreen in BOTTOM_BLEED_SCREENS) slideOutVertically(tween(SCREEN_FADE_IN_MS)) { it } else ExitTransition.None,
                ) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        NavigationBarItem(
                            selected = currentScreen == "calendar" || (currentScreen == "archived_report" && reportReturnScreen == "calendar"),
                            onClick = { currentScreen = "calendar" },
                            icon = { Icon(painterResource(R.drawable.ic_calendar), contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_calendar)) }
                        )
                        NavigationBarItem(
                            selected = currentScreen in setOf("community", "community_detail", "group_detail", "group_chat", "group_create", "club_detail", "club_create", "post_detail", "post_editor", "user_profile", "group_invites"),
                            onClick = { currentScreen = "community" },
                            icon = { Icon(painterResource(R.drawable.ic_groups), contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_community)) }
                        )
                        RunTabItem(
                            selected = currentScreen == "route_input" || currentScreen == "route_result" || currentScreen == "linked_route",
                            onClick = { currentScreen = if (isRunActive) "run_navigation" else "route_input" }
                        )
                        NavigationBarItem(
                            selected = currentScreen == "challenge",
                            onClick = { currentScreen = "challenge" },
                            icon = { Icon(painterResource(R.drawable.ic_trophy), contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_challenge)) }
                        )
                        NavigationBarItem(
                            selected = currentScreen in setOf("MyPage", "saved_detail", "running_style", "report_archive") ||
                                (currentScreen == "archived_report" && reportReturnScreen != "calendar"),
                            onClick = { currentScreen = "MyPage" },
                            icon = { Icon(painterResource(R.drawable.ic_account_circle), contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_my_page)) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        CompositionLocalProvider(LocalAppMessages provides appMessages) {
            val bottomPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding())
            SharedTransitionLayout {
                CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                    AnimatedContent(
                        targetState = currentScreen,
                        transitionSpec = {
                            val enter = if (targetState in BOTTOM_BLEED_SCREENS) EnterTransition.None
                                else fadeIn(tween(SCREEN_FADE_IN_MS, delayMillis = 60)) + scaleIn(tween(SCREEN_FADE_IN_MS, delayMillis = 60), initialScale = 0.97f)
                            enter.togetherWith(fadeOut(tween(120)))
                        },
                        label = "screen"
                    ) { screen ->
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (screen in BOTTOM_BLEED_SCREENS) Modifier
                                        else Modifier.padding(bottomPadding).consumeWindowInsets(bottomPadding)
                                    )
                                    .then(if (screen in FULL_BLEED_SCREENS) Modifier else Modifier.statusBarsPadding())
                            ) {
                                when (screen) {
                                    "splash" -> SplashScreen(
                                        authViewModel = authViewModel,
                                        onNext = { currentScreen = "route_input" }
                                    )
                                    "login" -> LoginScreen(
                                        authViewModel = authViewModel,
                                        onLoginSuccess = ::onAuthenticated,
                                        onSignUpClick = { currentScreen = "signup" },
                                        onForgotPassword = { currentScreen = "password_reset" },
                                        onNotNow = {
                                            saveAfterLogin = false
                                            currentScreen = loginReturnScreen
                                        }
                                    )
                                    "password_reset" -> PasswordResetScreen(
                                        viewModel = viewModel(),
                                        onBackToLogin = { currentScreen = "login" }
                                    )
                                    "signup" -> SignUpScreen(
                                        authViewModel = authViewModel,
                                        onSignUpSuccess = ::onAuthenticated,
                                        onLogInClick = { currentScreen = "login" }
                                    )
                                    "route_input" -> RouteInputScreen(
                                        routeViewModel = routeViewModel,
                                        onStartFree = {
                                            openRun(
                                                RunTarget(
                                                    lines = emptyList(),
                                                    distanceMeters = 0,
                                                    isFree = true,
                                                    paceAlertSettings = routeViewModel.paceAlertSettingsForFreeRun(),
                                                ),
                                                returnTo = "route_input",
                                            )
                                        },
                                        onGenerate = {
                                            if (!authViewModel.isLoggedIn && authViewModel.isGuestTrialUsed) {
                                                loginPrompt = LOGIN_PROMPT_TRIAL
                                            } else {
                                                currentScreen = "generating"
                                            }
                                        }
                                    )
                                    "generating" -> GeneratingScreen(
                                        routeViewModel = routeViewModel,
                                        onComplete = {
                                            authViewModel.markGuestTrialUsed()
                                            currentScreen = "route_result"
                                        },
                                        onFailure = { currentScreen = "route_input" }
                                    )
                                    "route_result" -> RouteResultScreen(
                                        routeViewModel = routeViewModel,
                                        onStartRun = {
                                            routeViewModel.generated?.let { generated ->
                                                openRun(
                                                    RunTarget(
                                                        lines = generated.route.route,
                                                        distanceMeters = generated.route.distance,
                                                        routeId = routeViewModel.savedRouteId(generated.temporaryRouteId),
                                                        temporaryRouteId = generated.temporaryRouteId,
                                                        startName = routeViewModel.pendingStart?.name.orEmpty(),
                                                        plan = routeViewModel.runPlan,
                                                        uphillSections = routeViewModel.uphillSections,
                                                    ),
                                                    returnTo = "route_result"
                                                )
                                            }
                                        },
                                        onSave = {
                                            if (authViewModel.isLoggedIn) routeViewModel.save() else loginPrompt = LOGIN_PROMPT_SAVE
                                        },
                                        isLoggedIn = authViewModel.isLoggedIn,
                                        onLogInToShare = { loginPrompt = LOGIN_PROMPT_SHARE_ROUTE },
                                        onShared = { sharedRouteId ->
                                            appMessages.show(sharedMessage)
                                            selectedSharedRouteId = sharedRouteId
                                            sharedDetailReturnScreen = "route_result"
                                            currentScreen = "community_detail"
                                        },
                                        onOpenShared = { sharedRouteId ->
                                            selectedSharedRouteId = sharedRouteId
                                            sharedDetailReturnScreen = "route_result"
                                            currentScreen = "community_detail"
                                        }
                                    )
                                    "run_navigation" -> runViewModel.target?.let { target ->
                                        val result = runViewModel.result
                                        if (result == null) {
                                            RunNavigationScreen(
                                                routePoints = runViewModel.routePoints,
                                                routeProgress = runViewModel.routeProgress,
                                                isOffRoute = runViewModel.isOffRoute,
                                                offRouteTotals = runViewModel::offRouteTotals,
                                                routeDistanceMeters = target.distanceMeters,
                                                plan = target.plan,
                                                paceAlertSettings = target.paceAlertSettings,
                                                onClose = { currentScreen = runReturnScreen },
                                                onRunFinished = { runResult ->
                                                    runViewModel.finish(runResult, authViewModel.isLoggedIn)
                                                },
                                                isFree = target.isFree,
                                                isMakingReturnRoute = runViewModel.isMakingReturnRoute,
                                                onMakeReturnRoute = { from, to, meters ->
                                                    runViewModel.makeReturnRoute(from, to, meters, appLanguage)
                                                },
                                            )
                                        } else {
                                            BackHandler { currentScreen = runReturnScreen }
                                            RunReportScreen(
                                                result = result,
                                                plan = target.plan,
                                                isLoggedIn = authViewModel.isLoggedIn,
                                                recordState = runViewModel.recordState,
                                                reportState = runViewModel.reportState,
                                                runRating = runViewModel.runRating,
                                                onRate = runViewModel::rateRun,
                                                onRetryReport = runViewModel::loadReport,
                                                onRetryRecord = runViewModel::retryRecord,
                                                onPlanNextRun = { plan ->
                                                    routeViewModel.applyPlan(plan)
                                                    currentScreen = "route_input"
                                                },
                                                isFree = target.isFree,
                                                saveRouteState = runViewModel.saveRouteState,
                                                onSaveRoute = runViewModel::saveFreeRoute,
                                                onPlanSimilar = {
                                                    routeViewModel.planNextFromDistance(result.distanceMeters)
                                                    currentScreen = "route_input"
                                                },
                                                onDone = { currentScreen = runReturnScreen },
                                                shareAction = {
                                                    RunShareAction(
                                                        runViewModel = runViewModel,
                                                        isLoggedIn = authViewModel.isLoggedIn,
                                                        onShared = { sharedRouteId ->
                                                            appMessages.show(sharedMessage)
                                                            selectedSharedRouteId = sharedRouteId
                                                            sharedDetailReturnScreen = "community"
                                                            currentScreen = "community_detail"
                                                        },
                                                        onOpenShared = { sharedRouteId ->
                                                            selectedSharedRouteId = sharedRouteId
                                                            sharedDetailReturnScreen = "community"
                                                            currentScreen = "community_detail"
                                                        }
                                                    )
                                                },
                                            )
                                        }
                                    } ?: run {
                                        currentScreen = "route_input"
                                    }
                                    "community" -> CommunityScreen(
                                        unreadNotificationCount = notificationsViewModel.unreadCount,
                                        onOpenNotifications = openNotificationsFrom("community"),
                                        communityViewModel = communityViewModel,
                                        groupsViewModel = groupsViewModel,
                                        boardViewModel = boardViewModel,
                                        feedViewModel = feedViewModel,
                                        isLoggedIn = authViewModel.isLoggedIn,
                                        onRouteClick = { sharedRouteId ->
                                            selectedSharedRouteId = sharedRouteId
                                            sharedDetailReturnScreen = "community"
                                            currentScreen = "community_detail"
                                        },
                                        onGroupClick = { groupId ->
                                            selectedGroupId = groupId
                                            groupReturnScreen = "community"
                                            currentScreen = "group_detail"
                                        },
                                        onCreateGroup = { openCreateGroup(null, returnTo = "community") },
                                        onPostClick = { postId ->
                                            selectedPostId = postId
                                            postReturnScreen = "community"
                                            currentScreen = "post_detail"
                                        },
                                        onWritePost = {
                                            editingPostId = null
                                            currentScreen = "post_editor"
                                        },
                                        onLogInRequired = {
                                            loginPrompt = when {
                                                communityViewModel.selectedTab == 2 -> LOGIN_PROMPT_BOARD
                                                communityViewModel.selectedTab == 3 -> LOGIN_PROMPT_FEED
                                                clubsViewModel.showingClubs -> LOGIN_PROMPT_CLUB
                                                else -> LOGIN_PROMPT_GROUP
                                            }
                                        },
                                        onOpenInvites = {
                                            invitesReturnScreen = "community"
                                            currentScreen = "group_invites"
                                        },
                                        clubsViewModel = clubsViewModel,
                                        onOpenUser = ::openUser,
                                        onClubClick = { clubId ->
                                            selectedClubId = clubId
                                            clubReturnScreen = "community"
                                            currentScreen = "club_detail"
                                        },
                                        onCreateClub = { currentScreen = "club_create" }
                                    )
                                    "club_detail" -> selectedClubId?.let { clubId ->
                                        ClubDetailScreen(
                                            clubsViewModel = clubsViewModel,
                                            clubId = clubId,
                                            isLoggedIn = authViewModel.isLoggedIn,
                                            onBack = { currentScreen = clubReturnScreen },
                                            onGroupClick = { groupId ->
                                                selectedGroupId = groupId
                                                groupReturnScreen = "club_detail"
                                                currentScreen = "group_detail"
                                            },
                                            onCreateMeetup = { club ->
                                                openCreateGroup(null, returnTo = "club_detail", club = GroupClubChoice(club.id, club.name))
                                            },
                                            onLogInToJoin = { loginPrompt = LOGIN_PROMPT_CLUB_DETAIL },
                                            onOpenUser = ::openUser,
                                            onBlockUser = { username ->
                                                val isOwner = clubsViewModel.detail?.owner == username
                                                requestBlock(BlockRequest.User(username)) {
                                                    if (isOwner) currentScreen = clubReturnScreen
                                                    else clubsViewModel.loadDetail(clubId)
                                                }
                                            }
                                        )
                                    } ?: run {
                                        currentScreen = "community"
                                    }
                                    "club_create" -> CreateClubScreen(
                                        clubsViewModel = clubsViewModel,
                                        onBack = { currentScreen = "community" },
                                        onCreated = { clubId ->
                                            appMessages.show(clubCreatedMessage)
                                            selectedClubId = clubId
                                            clubReturnScreen = "community"
                                            communityViewModel.selectedTab = 1
                                            clubsViewModel.showingClubs = true
                                            currentScreen = "club_detail"
                                        }
                                    )
                                    "post_detail" -> selectedPostId?.let { postId ->
                                        PostDetailScreen(
                                            boardViewModel = boardViewModel,
                                            postId = postId,
                                            isLoggedIn = authViewModel.isLoggedIn,
                                            onBack = { currentScreen = postReturnScreen },
                                            onEdit = {
                                                editingPostId = postId
                                                currentScreen = "post_editor"
                                            },
                                            onLogInRequired = { loginPrompt = LOGIN_PROMPT_POST },
                                            onOpenUser = ::openUser,
                                            onBlock = { request, closesPost ->
                                                requestBlock(request) {
                                                    if (closesPost) currentScreen = postReturnScreen
                                                    else boardViewModel.loadDetail(postId)
                                                }
                                            }
                                        )
                                    }
                                    "post_editor" -> PostEditorScreen(
                                        boardViewModel = boardViewModel,
                                        editingPostId = editingPostId,
                                        onBack = { currentScreen = if (editingPostId == null) "community" else "post_detail" },
                                        onSaved = { postId ->
                                            selectedPostId = postId
                                            currentScreen = "post_detail"
                                        }
                                    )
                                    "group_detail" -> selectedGroupId?.let { groupId ->
                                        GroupDetailScreen(
                                            groupsViewModel = groupsViewModel,
                                            groupId = groupId,
                                            isLoggedIn = authViewModel.isLoggedIn,
                                            onBack = { currentScreen = groupReturnScreen },
                                            onRun = { group ->
                                                openRun(
                                                    RunTarget(
                                                        lines = group.route,
                                                        distanceMeters = group.routeDistance,
                                                        routeId = group.routeId,
                                                        startName = group.startName,
                                                        groupId = group.id
                                                    ),
                                                    returnTo = "group_detail"
                                                )
                                            },
                                            onOpenChat = { currentScreen = "group_chat" },
                                            onLogInToJoin = { loginPrompt = LOGIN_PROMPT_GROUP_DETAIL },
                                            onOpenUser = ::openUser,
                                            onBlockUser = { username -> requestBlock(BlockRequest.User(username)) {} },
                                            onOpenClub = { clubId ->
                                                if (groupReturnScreen == "club_detail" && selectedClubId == clubId) {
                                                    currentScreen = "club_detail"
                                                } else {
                                                    selectedClubId = clubId
                                                    clubReturnScreen = "group_detail"
                                                    currentScreen = "club_detail"
                                                }
                                            }
                                        )
                                    }
                                    "group_chat" -> selectedGroupId?.let { groupId ->
                                        GroupChatScreen(
                                            groupsViewModel = groupsViewModel,
                                            groupId = groupId,
                                            onBack = { currentScreen = "group_detail" },
                                            onBlockUser = { username -> requestBlock(BlockRequest.User(username)) {} }
                                        )
                                    }
                                    "group_create" -> CreateGroupScreen(
                                        groupsViewModel = groupsViewModel,
                                        initialRoute = groupRouteChoice,
                                        club = groupClubChoice,
                                        onBack = { currentScreen = groupCreateReturnScreen },
                                        onCreated = { groupId ->
                                            appMessages.show(groupCreatedMessage)
                                            selectedGroupId = groupId
                                            val club = groupClubChoice
                                            if (club != null && selectedClubId == club.clubId) {
                                                groupReturnScreen = "club_detail"
                                            } else {
                                                groupReturnScreen = "community"
                                                communityViewModel.selectedTab = 1
                                            }
                                            currentScreen = "group_detail"
                                        }
                                    )
                                    "community_detail" -> selectedSharedRouteId?.let { sharedRouteId ->
                                        SharedRouteDetailScreen(
                                            communityViewModel = communityViewModel,
                                            sharedRouteId = sharedRouteId,
                                            onBack = { currentScreen = sharedDetailReturnScreen },
                                            onRun = { shared ->
                                                openRun(
                                                    RunTarget(
                                                        lines = shared.route,
                                                        distanceMeters = shared.distance,
                                                        routeId = shared.routeId
                                                    ),
                                                    returnTo = "community_detail"
                                                )
                                            },
                                            onSave = {
                                                if (authViewModel.isLoggedIn) communityViewModel.save()
                                                else loginPrompt = LOGIN_PROMPT_SAVE_SHARED
                                            },
                                            isLoggedIn = authViewModel.isLoggedIn,
                                            onLogInToReview = { loginPrompt = LOGIN_PROMPT_REVIEW },
                                            onCreateGroup = { shared ->
                                                if (!authViewModel.isLoggedIn) {
                                                    loginPrompt = LOGIN_PROMPT_GROUP_SHARED
                                                } else {
                                                    openCreateGroup(
                                                        GroupRouteChoice(shared.routeId, shared.title, shared.distance),
                                                        returnTo = "community_detail"
                                                    )
                                                }
                                            },
                                            onOpenUser = ::openUser,
                                            onBlockUser = { username, isSharer ->
                                                requestBlock(BlockRequest.User(username)) {
                                                    if (isSharer) currentScreen = sharedDetailReturnScreen
                                                    else communityViewModel.loadDetail(sharedRouteId)
                                                }
                                            }
                                        )
                                    }
                                    "MyPage" -> if (!authViewModel.isLoggedIn) GuestMyPageScreen(
                                        onLogIn = { openAuth("login", returnTo = "MyPage", save = false) },
                                        onSignUp = { openAuth("signup", returnTo = "MyPage", save = false) }
                                    ) else MyPageScreen(
                                        myPageViewModel = myPageViewModel,
                                        onRouteClick = { routeId ->
                                            selectedRouteId = routeId
                                            currentScreen = "saved_detail"
                                        },
                                        onSharedRouteClick = { sharedRouteId ->
                                            selectedSharedRouteId = sharedRouteId
                                            sharedDetailReturnScreen = "MyPage"
                                            currentScreen = "community_detail"
                                        },
                                        onRunAgain = { run ->
                                            openRun(
                                                RunTarget(
                                                    lines = run.route,
                                                    distanceMeters = run.routeDistance,
                                                    routeId = run.routeId,
                                                    startName = run.startName
                                                ),
                                                returnTo = "MyPage"
                                            )
                                        },
                                        onCreateRoute = { currentScreen = "route_input" },
                                        onOpenRunningStyle = { currentScreen = "running_style" },
                                        onOpenReports = { currentScreen = "report_archive" },
                                        onOpenRunReport = { run ->
                                            reportArchiveViewModel.open(run)
                                            reportReturnScreen = "MyPage"
                                            currentScreen = "archived_report"
                                        },
                                        onOpenMyFollows = { username, type ->
                                            pendingFollowList = type
                                            openUser(username)
                                        },
                                        onOpenInvites = {
                                            invitesReturnScreen = "MyPage"
                                            currentScreen = "group_invites"
                                        },
                                        onOpenSettings = {
                                            settingsReturnScreen = "MyPage"
                                            currentScreen = "settings"
                                        }
                                    )
                                    "user_profile" -> profileStack.lastOrNull()?.let { username ->
                                        UserProfileScreen(
                                            viewModel = userProfileViewModel,
                                            username = username,
                                            isLoggedIn = authViewModel.isLoggedIn,
                                            onBack = ::closeUser,
                                            onOpenUser = ::openUser,
                                            onRouteClick = { sharedRouteId ->
                                                selectedSharedRouteId = sharedRouteId
                                                sharedDetailReturnScreen = "user_profile"
                                                currentScreen = "community_detail"
                                            },
                                            onGroupClick = { groupId ->
                                                selectedGroupId = groupId
                                                groupReturnScreen = "user_profile"
                                                currentScreen = "group_detail"
                                            },
                                            onPostClick = { postId ->
                                                selectedPostId = postId
                                                postReturnScreen = "user_profile"
                                                currentScreen = "post_detail"
                                            },
                                            onLogInRequired = { loginPrompt = LOGIN_PROMPT_FOLLOW },
                                            initialList = pendingFollowList,
                                            onInitialListShown = { pendingFollowList = null },
                                            onBlockChanged = ::onBlockChanged
                                        )
                                    } ?: run {
                                        currentScreen = profileReturnScreen
                                    }
                                    "group_invites" -> GroupInvitesScreen(
                                        groupsViewModel = groupsViewModel,
                                        onBack = { currentScreen = invitesReturnScreen },
                                        onOpenGroup = { groupId ->
                                            selectedGroupId = groupId
                                            groupReturnScreen = "group_invites"
                                            currentScreen = "group_detail"
                                        }
                                    )
                                    "challenge" -> ChallengeScreen(
                                        viewModel = challengeViewModel,
                                        isLoggedIn = authViewModel.isLoggedIn,
                                        onLogIn = { openAuth("login", returnTo = "challenge", save = false) },
                                        onSignUp = { openAuth("signup", returnTo = "challenge", save = false) },
                                        unreadNotificationCount = notificationsViewModel.unreadCount,
                                        onOpenNotifications = openNotificationsFrom("challenge")
                                    )
                                    "calendar" -> CalendarScreen(
                                        viewModel = calendarViewModel,
                                        isLoggedIn = authViewModel.isLoggedIn,
                                        onLogIn = { openAuth("login", returnTo = "calendar", save = false) },
                                        onSignUp = { openAuth("signup", returnTo = "calendar", save = false) },
                                        onGroupClick = { groupId ->
                                            selectedGroupId = groupId
                                            groupReturnScreen = "calendar"
                                            currentScreen = "group_detail"
                                        },
                                        onRunClick = { run ->
                                            reportArchiveViewModel.open(run)
                                            reportReturnScreen = "calendar"
                                            currentScreen = "archived_report"
                                        },
                                        unreadNotificationCount = notificationsViewModel.unreadCount,
                                        onOpenNotifications = openNotificationsFrom("calendar")
                                    )
                                    "notifications" -> NotificationsScreen(
                                        viewModel = notificationsViewModel,
                                        onBack = { currentScreen = notificationsReturnScreen },
                                        onOpen = { item ->
                                            NotificationNavigation.open(
                                                NotificationTarget(
                                                    kind = item.kind,
                                                    actor = item.actor,
                                                    groupId = item.groupId,
                                                    postId = item.postId,
                                                    sharedRouteId = item.sharedRouteId,
                                                )
                                            )
                                        },
                                        onOpenSettings = {
                                            settingsReturnScreen = "notifications"
                                            currentScreen = "settings"
                                        }
                                    )
                                    "settings" -> SettingsScreen(
                                        viewModel = notificationsViewModel,
                                        privacyViewModel = privacyViewModel,
                                        hasPassword = myPageViewModel.hasPassword,
                                        onPasswordChanged = myPageViewModel::markPasswordSet,
                                        showActivitySummary = myPageViewModel.showActivitySummary.takeIf { myPageViewModel.username != null },
                                        onShowActivitySummaryChange = myPageViewModel::setActivitySummaryVisible,
                                        onLoadProfile = { if (myPageViewModel.username == null) myPageViewModel.refresh() },
                                        onBack = { currentScreen = settingsReturnScreen },
                                        onLogout = {
                                            appScope.launch {
                                                Push.unregister(context)
                                                authViewModel.logout {
                                                    clearUserState()
                                                    currentScreen = "route_input"
                                                }
                                            }
                                        },
                                        onAccountDeleted = {
                                            authViewModel.logout {
                                                clearUserState()
                                                currentScreen = "route_input"
                                            }
                                            appMessages.show(accountDeletedMessage)
                                        },
                                        onOpenBlockedUsers = { currentScreen = "blocked_users" },
                                        onOpenAnonymousBlocks = { currentScreen = "anonymous_blocks" }
                                    )
                                    "blocked_users" -> BlockedUsersScreen(
                                        viewModel = blockedUsersViewModel,
                                        onBack = { currentScreen = "settings" },
                                        onOpenUser = ::openUser,
                                        onUnblocked = { username -> onBlockChanged(username, false) },
                                        onBlocked = { username -> onBlockChanged(username, true) }
                                    )
                                    "anonymous_blocks" -> AnonymousBlocksScreen(
                                        viewModel = blockedUsersViewModel,
                                        onBack = { currentScreen = "settings" },
                                        onUnblocked = { boardViewModel.refresh() }
                                    )
                                    "linked_route" -> LinkedRouteScreen(
                                        viewModel = linkedRouteViewModel,
                                        isLoggedIn = authViewModel.isLoggedIn,
                                        onBack = { currentScreen = linkedRouteReturnScreen },
                                        onRun = { route ->
                                            openRun(
                                                RunTarget(
                                                    lines = route.route,
                                                    distanceMeters = route.distance,
                                                    routeId = route.routeId,
                                                    startName = route.startName
                                                ),
                                                returnTo = "linked_route"
                                            )
                                        },
                                        onLogInToSave = { openAuth("login", returnTo = "linked_route", save = false) },
                                        onOpenCommunity = { sharedRouteId ->
                                            selectedSharedRouteId = sharedRouteId
                                            sharedDetailReturnScreen = "linked_route"
                                            currentScreen = "community_detail"
                                        }
                                    )
                                    "report_archive" -> ReportArchiveScreen(
                                        viewModel = reportArchiveViewModel,
                                        onBack = { currentScreen = "MyPage" },
                                        onOpen = { item ->
                                            reportArchiveViewModel.open(item)
                                            reportReturnScreen = "report_archive"
                                            currentScreen = "archived_report"
                                        }
                                    )
                                    "archived_report" -> ArchivedReportScreen(
                                        viewModel = reportArchiveViewModel,
                                        onBack = {
                                            reportArchiveViewModel.close()
                                            currentScreen = reportReturnScreen
                                        },
                                        onPlanNextRun = { plan ->
                                            routeViewModel.applyPlan(plan)
                                            currentScreen = "route_input"
                                        },
                                        onPlanSimilar = { meters ->
                                            routeViewModel.planNextFromDistance(meters)
                                            currentScreen = "route_input"
                                        }
                                    )
                                    "running_style" -> RunningStyleScreen(
                                        viewModel = runningStyleViewModel,
                                        onBack = { currentScreen = "MyPage" }
                                    )
                                    "saved_detail" -> selectedRouteId?.let { routeId ->
                                        SavedRouteDetailScreen(
                                            myPageViewModel = myPageViewModel,
                                            routeId = routeId,
                                            onBack = { currentScreen = "MyPage" },
                                            onCreateGroup = { choice -> openCreateGroup(choice, returnTo = "saved_detail") },
                                            onRun = { route ->
                                                openRun(
                                                    RunTarget(
                                                        lines = route.route,
                                                        distanceMeters = route.distance,
                                                        routeId = route.id,
                                                        startName = route.startName
                                                    ),
                                                    returnTo = "saved_detail"
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            pendingBlock?.let { block ->
                BlockConfirmDialog(
                    request = block.request,
                    onDismiss = { pendingBlock = null },
                    onConfirm = { confirmBlock(block) }
                )
            }

            loginPrompt?.let { reason ->
                LoginPromptDialog(
                    message = when (reason) {
                        LOGIN_PROMPT_SAVE -> R.string.login_prompt_save
                        LOGIN_PROMPT_SHARE_ROUTE -> R.string.login_prompt_share_route
                        LOGIN_PROMPT_SAVE_SHARED -> R.string.login_prompt_save_shared
                        LOGIN_PROMPT_REVIEW -> R.string.login_prompt_review
                        LOGIN_PROMPT_GROUP, LOGIN_PROMPT_GROUP_DETAIL, LOGIN_PROMPT_GROUP_SHARED -> R.string.login_prompt_group
                        LOGIN_PROMPT_BOARD, LOGIN_PROMPT_POST -> R.string.login_prompt_board
                        LOGIN_PROMPT_FOLLOW -> R.string.login_prompt_follow
                        LOGIN_PROMPT_BLOCK -> R.string.login_prompt_block
                        LOGIN_PROMPT_CLUB, LOGIN_PROMPT_CLUB_DETAIL -> R.string.login_prompt_club
                        LOGIN_PROMPT_FEED -> R.string.login_prompt_feed
                        else -> R.string.login_prompt_trial_used
                    },
                    onLogIn = {
                        loginPrompt = null
                        when (reason) {
                            LOGIN_PROMPT_SAVE -> openAuth("login", returnTo = "route_result", save = true)
                            LOGIN_PROMPT_SHARE_ROUTE -> openAuth("login", returnTo = "route_result", save = false)
                            LOGIN_PROMPT_SAVE_SHARED, LOGIN_PROMPT_REVIEW, LOGIN_PROMPT_GROUP_SHARED ->
                                openAuth("login", returnTo = "community_detail", save = false)
                            LOGIN_PROMPT_GROUP, LOGIN_PROMPT_BOARD, LOGIN_PROMPT_FEED -> openAuth("login", returnTo = "community", save = false)
                            LOGIN_PROMPT_POST -> openAuth("login", returnTo = "post_detail", save = false)
                            LOGIN_PROMPT_FOLLOW -> openAuth("login", returnTo = "user_profile", save = false)
                            LOGIN_PROMPT_BLOCK -> openAuth("login", returnTo = blockLoginReturn, save = false)
                            LOGIN_PROMPT_GROUP_DETAIL -> openAuth("login", returnTo = "group_detail", save = false)
                            LOGIN_PROMPT_CLUB -> openAuth("login", returnTo = "community", save = false)
                            LOGIN_PROMPT_CLUB_DETAIL -> openAuth("login", returnTo = "club_detail", save = false)
                            else -> openAuth("login", returnTo = "route_input", save = false)
                        }
                    },
                    onDismiss = { loginPrompt = null }
                )
            }
            runViewModel.interruptedRun?.takeIf { currentScreen != "splash" }?.let { snapshot ->
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text(stringResource(R.string.run_interrupted_title)) },
                    text = {
                        Text(
                            stringResource(
                                R.string.run_interrupted_message,
                                com.example.runtime.ui.common.formatDistance(snapshot.distanceMeters.roundToInt()),
                                com.example.runtime.ui.common.formatDuration(snapshot.elapsedSeconds),
                            )
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            if (runViewModel.recoverInterruptedRun()) {
                                runReturnScreen = "route_input"
                                currentScreen = "run_navigation"
                            }
                        }) { Text(stringResource(R.string.run_interrupted_save)) }
                    },
                    dismissButton = {
                        TextButton(onClick = runViewModel::discardInterruptedRun) {
                            Text(stringResource(R.string.run_interrupted_discard))
                        }
                    },
                )
            }
            if (showTelemetryConsentPrompt) {
                AlertDialog(
                    onDismissRequest = { showTelemetryConsentPrompt = false },
                    title = { Text(stringResource(R.string.telemetry_consent_title)) },
                    text = { Text(stringResource(R.string.telemetry_consent_message)) },
                    confirmButton = {
                        TextButton(onClick = {
                            Telemetry.setEnabled(context, true)
                            showTelemetryConsentPrompt = false
                        }) { Text(stringResource(R.string.telemetry_consent_allow)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showTelemetryConsentPrompt = false }) {
                            Text(stringResource(R.string.telemetry_consent_not_now))
                        }
                    },
                )
            }
        }
    }
}

private val FULL_BLEED_SCREENS = setOf("route_input", "generating", "route_result")
private val BOTTOM_BLEED_SCREENS = setOf("generating")
private const val SCREEN_FADE_IN_MS = 220
private val LINK_RETURN_EXCLUDED = setOf("splash", "login", "signup", "password_reset", "generating")
private const val LOGIN_PROMPT_TRIAL = "trial"
private const val LOGIN_PROMPT_SAVE = "save"
private const val LOGIN_PROMPT_SAVE_SHARED = "save_shared"
private const val LOGIN_PROMPT_REVIEW = "review"
private const val LOGIN_PROMPT_GROUP = "group"
private const val LOGIN_PROMPT_GROUP_DETAIL = "group_detail"
private const val LOGIN_PROMPT_GROUP_SHARED = "group_shared"
private const val LOGIN_PROMPT_BOARD = "board"
private const val LOGIN_PROMPT_POST = "post"
private const val LOGIN_PROMPT_SHARE_ROUTE = "share_route"
private const val LOGIN_PROMPT_FOLLOW = "follow"
private const val LOGIN_PROMPT_BLOCK = "block"
private const val LOGIN_PROMPT_CLUB = "club"
private const val LOGIN_PROMPT_CLUB_DETAIL = "club_detail"
private const val LOGIN_PROMPT_FEED = "feed"

private class PendingBlock(val request: BlockRequest, val onBlocked: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowScope.RunTabItem(selected: Boolean, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val glowing = selected || pressed
    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        NavigationBarItem(
            selected = selected,
            onClick = onClick,
            interactionSource = interactionSource,
            colors = NavigationBarItemDefaults.colors(indicatorColor = androidx.compose.ui.graphics.Color.Transparent),
            icon = {
                Box(
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                    modifier = Modifier
                        .size(RUN_GLOW_SIZE)
                        .background(
                            if (glowing) RUN_GLOW_COLOR else androidx.compose.ui.graphics.Color.Transparent,
                            androidx.compose.foundation.shape.CircleShape
                        )
                ) {
                    Box(
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                        modifier = Modifier
                            .size(52.dp)
                            .shadow(
                                elevation = if (glowing) 10.dp else 0.dp,
                                shape = androidx.compose.foundation.shape.CircleShape,
                                ambientColor = RUN_SHADOW_COLOR,
                                spotColor = RUN_SHADOW_COLOR
                            )
                            .background(com.example.runtime.ui.theme.Lime, androidx.compose.foundation.shape.CircleShape)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_directions_run),
                            contentDescription = null,
                            tint = com.example.runtime.ui.theme.Charcoal,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            },
            label = { Text(stringResource(R.string.nav_route), fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Bold else null) }
        )
    }
}

private val RUN_GLOW_SIZE = 62.dp
private val RUN_GLOW_COLOR = androidx.compose.ui.graphics.Color(0x663F7A00)
private val RUN_SHADOW_COLOR = androidx.compose.ui.graphics.Color(0xFF2F5E00)
