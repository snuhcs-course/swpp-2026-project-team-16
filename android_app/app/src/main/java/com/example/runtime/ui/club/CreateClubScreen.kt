package com.example.runtime.ui.club

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.runtime.R
import com.example.runtime.ui.common.AccentButton
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.common.doneKeyboardOptions
import com.example.runtime.ui.common.hideKeyboardActions
import com.example.runtime.ui.group.GroupActionState
import com.example.runtime.ui.theme.Spacing

@Composable
fun CreateClubScreen(
    clubsViewModel: ClubsViewModel,
    onBack: () -> Unit,
    onCreated: (Int) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var area by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    val isCreating = clubsViewModel.createState == GroupActionState.Working

    LaunchedEffect(Unit) {
        clubsViewModel.resetCreate()
    }
    LaunchedEffect(name) {
        if (clubsViewModel.createState is GroupActionState.Failed) clubsViewModel.resetCreate()
    }
    BackHandler(onBack = onBack)

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
            }
            Text(stringResource(R.string.create_club_title), style = MaterialTheme.typography.titleMedium)
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.m)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_CLUB_NAME_LENGTH) },
                label = { Text(stringResource(R.string.label_club_name)) },
                singleLine = true,
                keyboardOptions = doneKeyboardOptions(),
                keyboardActions = hideKeyboardActions(),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(Spacing.s))
            OutlinedTextField(
                value = area,
                onValueChange = { area = it.take(MAX_CLUB_AREA_LENGTH) },
                label = { Text(stringResource(R.string.label_club_area)) },
                placeholder = { Text(stringResource(R.string.club_area_hint)) },
                singleLine = true,
                keyboardOptions = doneKeyboardOptions(),
                keyboardActions = hideKeyboardActions(),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(Spacing.s))
            OutlinedTextField(
                value = description,
                onValueChange = { description = it.take(MAX_CLUB_DESCRIPTION_LENGTH) },
                label = { Text(stringResource(R.string.label_club_description)) },
                minLines = 4,
                keyboardOptions = doneKeyboardOptions(),
                keyboardActions = hideKeyboardActions(),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(Spacing.l))
        }
        (clubsViewModel.createState as? GroupActionState.Failed)?.let {
            Text(
                it.message.asString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth().padding(start = Spacing.m, end = Spacing.m, top = Spacing.s)
            )
        }
        AccentButton(
            text = stringResource(if (isCreating) R.string.creating else R.string.action_create_club),
            icon = R.drawable.ic_groups,
            onClick = { clubsViewModel.create(name, description, area, onCreated) },
            enabled = !isCreating,
            modifier = Modifier.fillMaxWidth().padding(Spacing.m)
        )
    }
}
