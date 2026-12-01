package com.example.runtime.ui.route

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.remote.RouteLinkData
import com.example.runtime.ui.common.AccentButton
import com.example.runtime.ui.common.LocalAppMessages
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.common.formatDistance
import com.example.runtime.ui.common.placeholder
import com.example.runtime.ui.theme.Spacing

@Composable
fun LinkedRouteScreen(
    viewModel: LinkedRouteViewModel,
    isLoggedIn: Boolean,
    onBack: () -> Unit,
    onRun: (RouteLinkData) -> Unit,
    onLogInToSave: () -> Unit,
    onOpenCommunity: (Int) -> Unit,
) {
    BackHandler(onBack = onBack)
    val messages = LocalAppMessages.current
    val savedMessage = stringResource(R.string.route_saved_message)
    val saveFailedMessage = (viewModel.saveState as? SaveState.Failed)?.message?.asString()
    LaunchedEffect(viewModel.saveState) {
        when (viewModel.saveState) {
            SaveState.Saved -> messages?.show(savedMessage)
            is SaveState.Failed -> saveFailedMessage?.let { messages?.show(it) }
            else -> Unit
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
            }
            Text(stringResource(R.string.linked_route_title), style = MaterialTheme.typography.titleMedium)
        }
        when (val state = viewModel.state) {
            null, is LinkedRouteState.Loading -> Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.padding(Spacing.m)
            ) {
                Box(modifier = Modifier.fillMaxWidth().height(280.dp).placeholder(MaterialTheme.shapes.large))
                Box(modifier = Modifier.fillMaxWidth(0.7f).height(24.dp).placeholder())
                Box(modifier = Modifier.fillMaxWidth(0.4f).height(32.dp).placeholder())
            }
            is LinkedRouteState.Failed -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().padding(Spacing.l)
            ) {
                Text(state.message.asString(), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::retry) { Text(stringResource(R.string.action_retry)) }
            }
            is LinkedRouteState.Loaded -> LinkedRouteContent(
                route = state.route,
                saveState = viewModel.saveState,
                onRun = { onRun(state.route) },
                onSave = { if (isLoggedIn) viewModel.save() else onLogInToSave() },
                onOpenCommunity = onOpenCommunity
            )
        }
    }
}

@Composable
private fun LinkedRouteContent(
    route: RouteLinkData,
    saveState: SaveState,
    onRun: () -> Unit,
    onSave: () -> Unit,
    onOpenCommunity: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.m)
    ) {
        RouteMap(
            lines = route.route,
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(MaterialTheme.shapes.large)
        )
        Spacer(modifier = Modifier.height(Spacing.m))
        Text(route.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(formatDistance(route.distance), style = MaterialTheme.typography.displaySmall)
        if (route.briefing.isNotBlank()) {
            Spacer(modifier = Modifier.height(Spacing.s))
            Text(
                route.briefing,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(Spacing.l))
        AccentButton(
            text = stringResource(R.string.linked_route_run),
            icon = R.drawable.ic_directions_run,
            onClick = onRun,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(Spacing.s))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            OutlinedButton(
                onClick = onSave,
                enabled = saveState == SaveState.Idle || saveState is SaveState.Failed,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text(
                    stringResource(
                        when (saveState) {
                            SaveState.Saving -> R.string.saving
                            SaveState.Saved -> R.string.saved
                            else -> R.string.action_save
                        }
                    )
                )
            }
            route.sharedRouteId?.let { sharedRouteId ->
                OutlinedButton(
                    onClick = { onOpenCommunity(sharedRouteId) },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text(stringResource(R.string.action_view_in_community), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(modifier = Modifier.height(Spacing.l))
    }
}
