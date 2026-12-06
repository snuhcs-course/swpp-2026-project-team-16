package com.example.runtime.widget

import android.content.Context
import android.content.Intent
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.runtime.MainActivity
import com.example.runtime.R
import com.example.runtime.data.auth.TokenStorage
import com.example.runtime.data.push.NotificationNavigation
import com.example.runtime.ui.theme.Charcoal
import com.example.runtime.ui.theme.Ink
import com.example.runtime.ui.theme.InkContainerHighest
import com.example.runtime.ui.theme.InkSurface
import com.example.runtime.ui.theme.InkText
import com.example.runtime.ui.theme.InkTextVariant
import com.example.runtime.ui.theme.Lime
import com.example.runtime.ui.theme.Paper
import com.example.runtime.ui.theme.PaperContainerHighest
import com.example.runtime.ui.theme.PaperSurface
import com.example.runtime.ui.theme.PaperText
import com.example.runtime.ui.theme.PaperTextVariant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId

class HomeWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = HomeWidgetStore(context)
        val tokenStorage = TokenStorage(context)
        val repository = HomeWidgetRepository()
        val initial = store.load()
            ?: if (tokenStorage.load() != null) HomeWidgetState.emptyWeek(currentWeek()) else HomeWidgetState.LoggedOut
        provideContent {
            val cached by store.state.collectAsState(initial)
            val refresh by store.refreshRequests.collectAsState(-1)
            LaunchedEffect(refresh) {
                delay(REFRESH_DEBOUNCE_MS)
                withTimeoutOrNull(REFRESH_TIMEOUT_MS) {
                    repository.load(tokenStorage.load(), store.load())?.let { store.save(it) }
                }
            }
            GlanceTheme(colors = WidgetColors) {
                HomeWidgetContent(cached ?: initial)
            }
        }
    }

    companion object {
        val SMALL = DpSize(110.dp, 110.dp)
        val MEDIUM = DpSize(250.dp, 110.dp)
        private const val REFRESH_DEBOUNCE_MS = 400L
        private const val REFRESH_TIMEOUT_MS = 35_000L

        fun currentWeek(): WidgetWeek = WidgetWeek.of(Instant.now(), ZoneId.systemDefault())
    }
}

class HomeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HomeWidget()
}

object HomeWidgets {
    @Volatile
    private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    fun requestRefresh() {
        val context = appContext ?: return
        scope.launch {
            runCatching {
                if (GlanceAppWidgetManager(context).getGlanceIds(HomeWidget::class.java).isEmpty()) return@launch
                HomeWidgetStore(context).requestRefresh()
                HomeWidget().updateAll(context)
            }
        }
    }
}

private val WidgetColors = ColorProviders(
    light = lightColorScheme(
        primary = Charcoal,
        onPrimary = Lime,
        primaryContainer = Lime,
        onPrimaryContainer = Charcoal,
        background = Paper,
        onBackground = PaperText,
        surface = PaperSurface,
        onSurface = PaperText,
        surfaceVariant = PaperContainerHighest,
        onSurfaceVariant = PaperTextVariant,
    ),
    dark = darkColorScheme(
        primary = Lime,
        onPrimary = Charcoal,
        primaryContainer = Lime,
        onPrimaryContainer = Charcoal,
        background = Ink,
        onBackground = InkText,
        surface = InkSurface,
        onSurface = InkText,
        surfaceVariant = InkContainerHighest,
        onSurfaceVariant = InkTextVariant,
    ),
)

private fun openAppIntent(context: Context): Intent = Intent(context, MainActivity::class.java)

private fun planRunIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
    .putExtra(NotificationNavigation.EXTRA_KIND, NotificationNavigation.KIND_PLAN_RUN)

@Composable
private fun HomeWidgetContent(state: HomeWidgetState) {
    val context = LocalContext.current
    val medium = LocalSize.current.width >= HomeWidget.MEDIUM.width
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .background(GlanceTheme.colors.surface)
            .clickable(actionStartActivity(openAppIntent(context)))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        when (state) {
            HomeWidgetState.LoggedOut -> LoggedOutContent()
            is HomeWidgetState.Week -> {
                val week = state.forWeek(HomeWidget.currentWeek())
                if (medium) MediumWeekContent(week) else SmallWeekContent(week)
            }
        }
    }
}

@Composable
private fun LoggedOutContent() {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.Start,
    ) {
        Box(
            modifier = GlanceModifier
                .cornerRadius(12.dp)
                .background(GlanceTheme.colors.primaryContainer)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = context.getString(R.string.app_name),
                style = TextStyle(
                    color = GlanceTheme.colors.onPrimaryContainer,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Spacer(GlanceModifier.height(10.dp))
        Text(
            text = context.getString(R.string.widget_logged_out_message),
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
            maxLines = 3,
        )
    }
}

@Composable
private fun SmallWeekContent(week: HomeWidgetState.Week) {
    val context = LocalContext.current
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Caption(context.getString(R.string.widget_this_week))
        Spacer(GlanceModifier.defaultWeight())
        Distance(week.distanceMeters, valueSize = 30.sp)
        Text(
            text = runsText(context, week.runs),
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp),
            maxLines = 1,
        )
        Spacer(GlanceModifier.defaultWeight())
        when {
            week.hasGoal -> GoalBar(week)
            week.streakDays > 0 -> Streak(week.streakDays)
        }
    }
}

@Composable
private fun MediumWeekContent(week: HomeWidgetState.Week) {
    val context = LocalContext.current
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = GlanceModifier.defaultWeight()) {
                Caption(context.getString(R.string.widget_this_week_running))
            }
            if (week.streakDays > 0) Streak(week.streakDays)
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Distance(week.distanceMeters, valueSize = 32.sp)
                Text(
                    text = runsText(context, week.runs),
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            PlanRunButton(actionStartActivity(planRunIntent(context)))
        }
        Spacer(GlanceModifier.defaultWeight())
        if (week.hasGoal) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = GlanceModifier.defaultWeight()) { GoalBar(week, showLabel = false) }
                Spacer(GlanceModifier.width(10.dp))
                Text(
                    text = goalText(context, week),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        } else {
            Text(
                text = context.getString(R.string.widget_no_goal),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Caption(text: String) {
    Text(
        text = text,
        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium),
        maxLines = 1,
    )
}

@Composable
private fun Distance(meters: Int, valueSize: TextUnit) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = widgetKm(meters),
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = valueSize, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Spacer(GlanceModifier.width(3.dp))
        Text(
            text = context.getString(R.string.widget_km),
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 15.sp, fontWeight = FontWeight.Medium),
            modifier = GlanceModifier.padding(bottom = 4.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun Streak(days: Int) {
    val context = LocalContext.current
    Text(
        text = context.resources.getQuantityString(R.plurals.widget_streak_days, days, days),
        style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
        maxLines = 1,
    )
}

@Composable
private fun GoalBar(week: HomeWidgetState.Week, showLabel: Boolean = true) {
    val context = LocalContext.current
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        if (showLabel) {
            Text(
                text = context.getString(R.string.widget_goal_percent, week.goalPercent),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(4.dp))
        }
        LinearProgressIndicator(
            progress = week.goalProgress,
            modifier = GlanceModifier.fillMaxWidth().height(8.dp).cornerRadius(4.dp),
            color = GlanceTheme.colors.primary,
            backgroundColor = GlanceTheme.colors.surfaceVariant,
        )
    }
}

@Composable
private fun PlanRunButton(onClick: Action) {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier
            .cornerRadius(20.dp)
            .background(GlanceTheme.colors.primaryContainer)
            .clickable(onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = context.getString(R.string.widget_plan_run),
            style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

private fun runsText(context: Context, runs: Int): String =
    if (runs == 0) context.getString(R.string.widget_no_runs)
    else context.resources.getQuantityString(R.plurals.widget_runs, runs, runs)

private fun goalText(context: Context, week: HomeWidgetState.Week): String =
    if (week.goalReached) context.getString(R.string.widget_goal_reached, widgetGoalKm(week.goalMeters))
    else context.getString(R.string.widget_goal_progress, widgetGoalKm(week.goalMeters), week.goalPercent)
