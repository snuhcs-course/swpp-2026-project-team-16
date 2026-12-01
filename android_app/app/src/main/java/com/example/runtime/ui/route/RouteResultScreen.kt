package com.example.runtime.ui.route

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.runtime.R
import com.example.runtime.data.remote.GeneratedRouteData
import com.example.runtime.ui.common.AccentButton
import com.example.runtime.ui.common.accentButtonColors
import com.example.runtime.ui.common.GlassSurface
import com.example.runtime.ui.common.LocalAppMessages
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.common.formatDistance
import com.example.runtime.ui.common.formatKm
import com.example.runtime.ui.common.glassBorderColor
import com.example.runtime.ui.common.glassColor
import com.example.runtime.ui.common.placeholder
import com.example.runtime.ui.community.ShareRouteDialog
import com.example.runtime.ui.theme.LocalDarkTheme
import com.example.runtime.ui.theme.Spacing
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private val CARD_HEIGHT = 196.dp
private val ACTION_HEIGHT = 52.dp

// 6. Route Result Screen (화면 6)
@Composable
fun RouteResultScreen(
    routeViewModel: RouteViewModel,
    onStartRun: () -> Unit,
    onSave: () -> Unit,
    isLoggedIn: Boolean,
    onLogInToShare: () -> Unit,
    onShared: (Int) -> Unit,
    onOpenShared: (Int) -> Unit,
) {
    val generated = routeViewModel.generated ?: return
    val context = LocalContext.current
    var showShareMenu by remember { mutableStateOf(false) }
    var showShareDialog by rememberSaveable { mutableStateOf(false) }
    val startName = routeViewModel.pendingStart?.name.orEmpty()
    val distanceText = formatDistance(generated.route.distance)
    val shareHeading = if (startName.isBlank()) stringResource(R.string.default_share_title_no_start, distanceText)
        else stringResource(R.string.default_share_title, startName, distanceText)
    val chooserTitle = stringResource(R.string.action_share)
    val saveState = routeViewModel.saveState
    val elevationLoadState = routeViewModel.elevationLoadState
    val routeSlopeSegments = routeViewModel.routeSlopeSegments
    val options = routeViewModel.options.ifEmpty { listOf(generated) }

    var showPanel by rememberSaveable { mutableStateOf(true) }
    var panelHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val pagerState = rememberPagerState(initialPage = routeViewModel.selectedOption) { options.size }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState, routeViewModel.routeGenerationRevision) {
        if (routeViewModel.routeGenerationRevision > 0) pagerState.scrollToPage(0)
        snapshotFlow { pagerState.settledPage }.collect(routeViewModel::selectOption)
    }

    SaveFeedback(routeId = generated.temporaryRouteId, saveState = saveState)

    Box(modifier = Modifier.fillMaxSize()) {
        RouteMap(
            lines = generated.route.route,
            modifier = Modifier.fillMaxSize(),
            onClick = { showPanel = !showPanel },
            slopeSegments = routeSlopeSegments,
            contentPadding = PaddingValues(
                top = 72.dp,
                bottom = if (showPanel) with(density) { panelHeightPx.toDp() } else 0.dp
            )
        )
        if (elevationLoadState == ElevationLoadState.Success &&
            routeSlopeSegments.isNotEmpty()
        ) {
            SlopeLegend(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(Spacing.m)
            )
        }
        AnimatedVisibility(
            visible = showPanel,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .onSizeChanged { panelHeightPx = it.height }
                    .padding(bottom = Spacing.m)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = Spacing.l),
                        pageSpacing = Spacing.s,
                        modifier = Modifier.fillMaxWidth()
                    ) { page ->
                        RouteOptionCard(
                            option = options[page],
                            index = page,
                            count = options.size,
                            isSelected = page == routeViewModel.selectedOption,
                            elevationLoadState = elevationLoadState,
                            elevationSummary = routeViewModel.steepSectionSummary,
                            modifier = Modifier
                                .height(CARD_HEIGHT)
                                .cardTurn(pagerState, page)
                        )
                    }
                    PageArrow(
                        visible = pagerState.currentPage > 0,
                        icon = R.drawable.ic_chevron_left,
                        description = stringResource(R.string.previous_route_option),
                        onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } },
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                    PageArrow(
                        visible = pagerState.currentPage < options.lastIndex,
                        icon = R.drawable.ic_chevron_right,
                        description = stringResource(R.string.next_route_option),
                        onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                }
                if (options.size > 1) {
                    PageDots(count = options.size, selected = pagerState.currentPage)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.l),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        stringResource(R.string.route_regenerate_prompt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = routeViewModel::regenerateRoutes,
                        enabled = !routeViewModel.isGenerating
                    ) {
                        if (routeViewModel.isGenerating) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(Spacing.xs))
                        }
                        Text(stringResource(R.string.route_regenerate))
                    }
                }
                routeViewModel.error?.let { message ->
                    Text(
                        message.asString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.l),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        FilledIconButton(
                            onClick = { showShareMenu = true },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = glassColor(),
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier.size(ACTION_HEIGHT)
                        ) {
                            Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.action_share))
                        }
                        DropdownMenu(expanded = showShareMenu, onDismissRequest = { showShareMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share_menu_other_apps)) },
                                onClick = {
                                    showShareMenu = false
                                    val mapsUrl = googleMapsRouteUrl(generated.route.route)
                                    val text = listOfNotNull(
                                        shareHeading,
                                        generated.route.briefing.takeIf { it.isNotBlank() },
                                        mapsUrl
                                    ).joinToString("\n\n")
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, shareHeading)
                                        putExtra(Intent.EXTRA_TEXT, text)
                                    }
                                    context.startActivity(Intent.createChooser(intent, chooserTitle))
                                }
                            )
                            val sharedId = routeViewModel.sharedRouteId
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(if (sharedId == null) R.string.share_dialog_title else R.string.action_view_in_community))
                                },
                                onClick = {
                                    showShareMenu = false
                                    when {
                                        sharedId != null -> onOpenShared(sharedId)
                                        !isLoggedIn -> onLogInToShare()
                                        else -> {
                                            routeViewModel.clearShareError()
                                            showShareDialog = true
                                        }
                                    }
                                }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(Spacing.s))
                    AccentButton(
                        text = stringResource(
                            when (saveState) {
                                SaveState.Saving -> R.string.saving
                                SaveState.Saved -> R.string.saved
                                else -> R.string.action_save
                            }
                        ),
                        icon = if (saveState == SaveState.Saved) R.drawable.ic_bookmark_added else R.drawable.ic_bookmark,
                        onClick = onSave,
                        enabled = saveState == SaveState.Idle || saveState is SaveState.Failed,
                        colors = if (LocalDarkTheme.current) {
                            ButtonDefaults.buttonColors(
                                containerColor = glassColor(),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                disabledContainerColor = glassColor(),
                                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        } else {
                            accentButtonColors()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(Spacing.s))
                    Button(
                        onClick = onStartRun,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .height(ACTION_HEIGHT)
                    ) {
                        Text(stringResource(R.string.run_start), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }

    if (showShareDialog) {
        ShareRouteDialog(
            defaultTitle = shareHeading,
            shareState = routeViewModel.shareState,
            onDismiss = { showShareDialog = false },
            onShare = { title, description ->
                routeViewModel.share(title, description) { sharedRouteId ->
                    showShareDialog = false
                    onShared(sharedRouteId)
                }
            }
        )
    }
}

@Composable
private fun PageArrow(
    visible: Boolean,
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        FilledIconButton(
            onClick = onClick,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            modifier = Modifier
                .padding(horizontal = Spacing.xs)
                .size(40.dp)
                .border(1.dp, glassBorderColor(), CircleShape)
        ) {
            Icon(painterResource(icon), contentDescription = description)
        }
    }
}

@Composable
private fun SaveFeedback(routeId: Int, saveState: SaveState) {
    val messages = LocalAppMessages.current
    val haptic = LocalHapticFeedback.current
    val savedMessage = stringResource(R.string.route_saved_message)
    val failedMessage = (saveState as? SaveState.Failed)?.message?.asString()
    var previous by remember { mutableStateOf(routeId to saveState) }

    LaunchedEffect(routeId, saveState) {
        val (previousId, previousState) = previous
        previous = routeId to saveState
        if (previousId != routeId || previousState != SaveState.Saving) return@LaunchedEffect
        when (saveState) {
            SaveState.Saved -> {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                messages?.show(savedMessage)
            }
            is SaveState.Failed -> {
                haptic.performHapticFeedback(HapticFeedbackType.Reject)
                failedMessage?.let { messages?.show(it) }
            }
            else -> Unit
        }
    }
}

private fun Modifier.cardTurn(pagerState: PagerState, page: Int): Modifier = graphicsLayer {
    val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
    val fraction = offset.absoluteValue.coerceIn(0f, 1f)
    val scale = lerp(1f, 0.86f, fraction)
    scaleX = scale
    scaleY = scale
    alpha = lerp(1f, 0.55f, fraction)
    rotationY = offset.coerceIn(-1f, 1f) * 18f
    cameraDistance = 16 * density
}

@Composable
private fun RouteOptionCard(
    option: GeneratedRouteData,
    index: Int,
    count: Int,
    isSelected: Boolean,
    elevationLoadState: ElevationLoadState,
    elevationSummary: String,
    modifier: Modifier = Modifier,
) {
    val route = option.route
    GlassSurface(modifier = modifier.fillMaxWidth().semantics { this.selected = isSelected }) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.l, vertical = Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (index == 0) {
                    Text(
                        stringResource(R.string.route_option_recommended),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 10.dp, vertical = Spacing.xs)
                    )
                } else {
                    Text(
                        stringResource(R.string.route_option_label, index + 1),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    "${index + 1} / $count",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(Spacing.xs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(formatKm(route.distance), style = MaterialTheme.typography.headlineSmall)
                    Spacer(modifier = Modifier.width(Spacing.xs))
                    Text(
                        stringResource(R.string.unit_km),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                CompactStat(
                    label = stringResource(R.string.stat_climb),
                    value = route.elevationGainM?.let { stringResource(R.string.value_meters, it) } ?: "–",
                    icon = R.drawable.ic_trending_up
                )
                Spacer(modifier = Modifier.width(Spacing.m))
                CompactStat(
                    label = stringResource(R.string.stat_traffic_lights),
                    value = route.trafficLightCount?.toString() ?: "—",
                    icon = R.drawable.ic_traffic
                ) // AI-assited with ChatGPT, 2026-10-16 ; reviewd by Soonyoung
            }
            if (route.isShortestPath) {
                Text(
                    stringResource(R.string.shortest_path_notice, formatDistance(route.distance)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HorizontalDivider(
                color = glassBorderColor(),
                modifier = Modifier.padding(vertical = Spacing.s)
            )
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                SectionLabel(stringResource(R.string.elevation_information))
                when {
                    !isSelected || elevationLoadState == ElevationLoadState.Loading -> PlaceholderLines()
                    elevationLoadState == ElevationLoadState.Success ->
                        Text(elevationSummary, style = MaterialTheme.typography.bodyMedium)
                    else -> Text(
                        stringResource(R.string.elevation_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(Spacing.s))
                SectionLabel(stringResource(R.string.llm_briefing))
                Text(route.briefing, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun CompactStat(label: String, value: String, @DrawableRes icon: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "$label $value" }
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(Spacing.xs))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = Spacing.xs)
    )
}

@Composable
private fun PlaceholderLines() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.fillMaxWidth().height(14.dp).placeholder())
        Box(modifier = Modifier.fillMaxWidth(0.6f).height(14.dp).placeholder())
    }
}

@Composable
private fun PageDots(count: Int, selected: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.s),
        horizontalArrangement = Arrangement.Center
    ) {
        repeat(count) { index ->
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .size(width = if (index == selected) 18.dp else 6.dp, height = 6.dp)
                    .clip(CircleShape)
                    .background(
                        if (index == selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline
                    )
            )
        }
    }
}

@Composable
private fun SlopeLegend(modifier: Modifier = Modifier) {
    GlassSurface(modifier = modifier, shape = MaterialTheme.shapes.extraLarge) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.m, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            SlopeLegendItem(
                color = steepUphillColor,
                label = stringResource(R.string.slope_legend_steep_uphill),
            )
            SlopeLegendItem(
                color = moderateUphillColor,
                label = stringResource(R.string.slope_legend_moderate_uphill),
            )
            SlopeLegendItem(
                color = levelRouteColor,
                label = stringResource(R.string.slope_legend_level),
            )
            SlopeLegendItem(
                color = downhillColor,
                label = stringResource(R.string.slope_legend_downhill),
            )
        }
    }
}

@Composable
private fun SlopeLegendItem(
    color: Color,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
