package com.example.runtime.ui.board

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.runtime.ui.common.LocalImage
import com.example.runtime.ui.common.RemoteImage
import com.example.runtime.ui.common.compressPhoto
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextAlign
import com.example.runtime.R
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.common.doneKeyboardOptions
import com.example.runtime.ui.common.hideKeyboardActions
import com.example.runtime.ui.theme.Spacing

@Composable
fun PostEditorScreen(
    boardViewModel: BoardViewModel,
    editingPostId: Int?,
    onBack: () -> Unit,
    onSaved: (Int) -> Unit,
) {
    val editing = boardViewModel.detail?.takeIf { editingPostId != null && it.id == editingPostId }
    var title by rememberSaveable { mutableStateOf(editing?.title.orEmpty()) }
    var body by rememberSaveable { mutableStateOf(editing?.body.orEmpty()) }
    var anonymous by rememberSaveable { mutableStateOf(editing?.anonymous ?: true) }
    val isSubmitting = boardViewModel.submitState == BoardSubmitState.Submitting
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isAddingPhotos by remember { mutableStateOf(false) }
    val photos = boardViewModel.draftPhotos
    val remaining = MAX_POST_PHOTOS - photos.size

    fun addPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        isAddingPhotos = true
        scope.launch {
            boardViewModel.addPhotos(uris.take(remaining).mapNotNull { context.compressPhoto(it) })
            isAddingPhotos = false
        }
    }

    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { addPhotos(listOf(it)) }
    }
    val pickMany = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_POST_PHOTOS)
    ) { uris -> addPhotos(uris) }

    fun openPicker() {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (remaining > 1) pickMany.launch(request) else pickOne.launch(request)
    }

    fun leave() {
        boardViewModel.endDraft()
        onBack()
    }

    LaunchedEffect(Unit) {
        boardViewModel.resetSubmit()
        boardViewModel.beginDraft(editing)
    }
    BackHandler(onBack = ::leave)

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = ::leave) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.action_cancel))
            }
            Text(
                stringResource(if (editingPostId == null) R.string.write_post_title else R.string.edit_post_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { boardViewModel.submitPost(editingPostId, title, body, anonymous, onSaved) },
                enabled = title.isNotBlank() && body.isNotBlank() && !isSubmitting && !isAddingPhotos,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier.padding(end = Spacing.s)
            ) {
                Text(stringResource(if (isSubmitting) R.string.saving else R.string.action_done))
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.m)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(MAX_POST_TITLE_LENGTH).replace("\n", " ") },
                placeholder = { Text(stringResource(R.string.label_post_title)) },
                singleLine = true,
                keyboardOptions = doneKeyboardOptions(),
                keyboardActions = hideKeyboardActions(),
                textStyle = MaterialTheme.typography.titleMedium,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(Spacing.s))
            OutlinedTextField(
                value = body,
                onValueChange = { body = it.take(MAX_POST_BODY_LENGTH) },
                placeholder = { Text(stringResource(R.string.label_post_body)) },
                minLines = 10,
                supportingText = {
                    Text("${body.length}/$MAX_POST_BODY_LENGTH", textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
            PhotoPickerRow(
                photos = photos,
                canAdd = remaining > 0 && !isAddingPhotos,
                isAdding = isAddingPhotos,
                onAdd = ::openPicker,
                onRemove = boardViewModel::removePhoto,
            )
            Spacer(modifier = Modifier.height(Spacing.s))
            if (editingPostId == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { anonymous = !anonymous }
                ) {
                    Checkbox(checked = anonymous, onCheckedChange = { anonymous = it })
                    Text(stringResource(R.string.board_post_anonymously), style = MaterialTheme.typography.bodyLarge)
                }
            }
            Text(
                stringResource(R.string.board_rules),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = Spacing.s)
            )
            (boardViewModel.submitState as? BoardSubmitState.Failed)?.let {
                Text(it.message.asString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun PhotoPickerRow(
    photos: List<PhotoDraft>,
    canAdd: Boolean,
    isAdding: Boolean,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), contentPadding = PaddingValues(vertical = Spacing.xs)) {
        item(key = "add") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .size(PHOTO_TILE)
                    .clip(MaterialTheme.shapes.medium)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                    .clickable(enabled = canAdd, onClick = onAdd)
            ) {
                if (isAdding) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        painterResource(R.drawable.ic_photo_camera),
                        contentDescription = stringResource(R.string.board_add_photos),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "${photos.size}/$MAX_POST_PHOTOS",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(photos, key = { it.key }) { photo ->
            Box(modifier = Modifier.size(PHOTO_TILE)) {
                val tile = Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium)
                when (photo) {
                    is PhotoDraft.Existing -> RemoteImage(photo.photo.url, contentDescription = null, maxSide = 256, modifier = tile)
                    is PhotoDraft.New -> LocalImage(photo.bytes, contentDescription = null, modifier = tile)
                }
                if (photo == photos.first()) {
                    Text(
                        stringResource(R.string.board_photo_preview),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                            .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.extraSmall)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable { onRemove(photo.key) }
                ) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.board_remove_photo),
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

private val PHOTO_TILE = 76.dp
