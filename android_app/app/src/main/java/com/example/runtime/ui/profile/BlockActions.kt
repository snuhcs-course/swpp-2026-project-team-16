package com.example.runtime.ui.profile

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtime.R
import com.example.runtime.data.repository.SocialRepository
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.common.toUiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

sealed interface BlockRequest {
    data class User(val username: String) : BlockRequest
    data class AnonymousPost(val postId: Int) : BlockRequest
    data class AnonymousComment(val commentId: Int) : BlockRequest
}

class BlockViewModel(
    private val repository: SocialRepository = SocialRepository(),
) : ViewModel() {

    var isWorking by mutableStateOf(false)
        private set

    fun block(request: BlockRequest, onBlocked: () -> Unit, onFailed: (UiText) -> Unit) {
        if (isWorking) return
        isWorking = true
        viewModelScope.launch {
            try {
                when (request) {
                    is BlockRequest.User -> repository.block(request.username)
                    is BlockRequest.AnonymousPost -> repository.blockPostAuthor(request.postId)
                    is BlockRequest.AnonymousComment -> repository.blockCommentAuthor(request.commentId)
                }
                onBlocked()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFailed(e.toUiText())
            } finally {
                isWorking = false
            }
        }
    }
}

@Composable
fun BlockConfirmDialog(request: BlockRequest, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val anonymous = request !is BlockRequest.User
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (request is BlockRequest.User) stringResource(R.string.block_dialog_title, request.username)
                else stringResource(R.string.anonymous_block_dialog_title)
            )
        },
        text = {
            Text(stringResource(if (anonymous) R.string.anonymous_block_dialog_message else R.string.block_dialog_message))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.action_block), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
fun BlockMenuButton(label: String, onBlock: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.menu))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(label, color = MaterialTheme.colorScheme.error) },
                onClick = {
                    expanded = false
                    onBlock()
                }
            )
        }
    }
}
