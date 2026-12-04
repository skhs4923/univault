package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DiscussionMessage
import com.example.data.repository.DiscussionRepository
import com.example.ui.viewmodel.DiscussionViewModel

@Composable
fun DiscussionScreen(
    viewModel: DiscussionViewModel,
    currentUserId: String,
    collegeOwnerId: String = ""
) {
    val selectedChannel by viewModel.selectedChannel.collectAsState()
    val channels by viewModel.channels.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val isSending by viewModel.isSending.collectAsState()
    val isManagingChannel by viewModel.isManagingChannel.collectAsState()
    val actionMessage by viewModel.actionMessage.collectAsState()

    var inputText by remember { mutableStateOf("") }
    var messageToEdit by remember { mutableStateOf<DiscussionMessage?>(null) }
    var messageToDelete by remember { mutableStateOf<DiscussionMessage?>(null) }

    var showCreateChannelDialog by remember { mutableStateOf(false) }
    var channelToRename by remember { mutableStateOf<String?>(null) }
    var channelToDelete by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()
    val isCurrentChannelProtected = DiscussionViewModel.isProtectedChannel(selectedChannel)
    val canManageCurrentChannel = if (collegeOwnerId.isNotBlank()) {
        DiscussionViewModel.canRenameOrDeleteChannel(selectedChannel, currentUserId, collegeOwnerId)
    } else {
        !isCurrentChannelProtected && viewModel.isCollegeOwner
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Channel Bar with Custom Channel Creation
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            channels.forEach { channel ->
                FilterChip(
                    selected = selectedChannel.equals(channel, ignoreCase = true),
                    onClick = { viewModel.selectChannel(channel) },
                    label = { Text("#$channel") },
                    modifier = Modifier.testTag("discuss_channel_chip_$channel")
                )
            }

            AssistChip(
                onClick = { showCreateChannelDialog = true },
                enabled = !isManagingChannel,
                label = { Text("New Channel") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("add_discuss_channel_chip")
            )
        }

        // Active Channel Header Strip (Rename / Delete for custom channels, Protected badge for defaults)
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "#$selectedChannel",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(8.dp))
                if (isCurrentChannelProtected) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Default Channel",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "Custom Channel",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (isManagingChannel) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else if (canManageCurrentChannel) {
                    IconButton(
                        onClick = { channelToRename = selectedChannel },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("rename_discuss_channel_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Rename #$selectedChannel",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { channelToDelete = selectedChannel },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("delete_discuss_channel_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete #$selectedChannel",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        if (!actionMessage.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = actionMessage.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { viewModel.clearActionMessage() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Dismiss", fontSize = 11.sp)
                    }
                }
            }
        }

        // Messages List
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Forum,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Welcome to #$selectedChannel",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Start discussing course concepts, exam doubts, and notes with university peers in real-time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    val isMe = msg.userId == currentUserId
                    var menuExpanded by remember(msg.id) { mutableStateOf(false) }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Top
                    ) {
                        if (!isMe) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }

                        if (isMe) {
                            Box {
                                IconButton(
                                    onClick = { menuExpanded = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("discuss_msg_menu_${msg.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "Edit or delete message",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Edit message") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            messageToEdit = msg
                                        },
                                        modifier = Modifier.testTag("discuss_edit_msg_${msg.id}")
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Delete message",
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            messageToDelete = msg
                                        },
                                        modifier = Modifier.testTag("discuss_delete_msg_${msg.id}")
                                    )
                                }
                            }
                        }

                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                            ),
                            modifier = Modifier
                                .widthIn(max = 272.dp)
                                .then(
                                    if (isMe) {
                                        Modifier.clickable { menuExpanded = true }
                                    } else {
                                        Modifier
                                    }
                                )
                                .testTag("discuss_msg_card_${msg.id}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                if (!isMe) {
                                    Text(
                                        text = msg.userName.ifBlank { "Peer Student" },
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                }
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (msg.isEdited) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "Edited",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontStyle = FontStyle.Italic,
                                            fontSize = 10.sp
                                        ),
                                        color = if (isMe) {
                                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Input row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("peer_message_input"),
                placeholder = { Text("Message #$selectedChannel...") },
                maxLines = 3,
                shape = RoundedCornerShape(18.dp)
            )

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = {
                    if (inputText.isNotBlank() && !isSending) {
                        viewModel.sendMessage(inputText)
                        inputText = ""
                    }
                },
                enabled = inputText.isNotBlank() && !isSending,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (inputText.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .testTag("peer_message_send_button")
            ) {
                if (isSending) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send",
                        tint = if (inputText.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    // Create Custom Channel Dialog
    if (showCreateChannelDialog) {
        var channelNameInput by remember { mutableStateOf("") }
        val previewName = DiscussionViewModel.normalizeChannelName(channelNameInput)

        AlertDialog(
            onDismissRequest = { showCreateChannelDialog = false },
            title = { Text("Create Custom Channel") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Start a dedicated discussion channel for a course, lab, or study group.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = channelNameInput,
                        onValueChange = { channelNameInput = it.take(DiscussionViewModel.MAX_CHANNEL_NAME_LENGTH) },
                        label = { Text("Channel Name") },
                        placeholder = { Text("e.g., cs-301 or midterm-review") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_channel_name_input")
                    )
                    if (previewName.isNotBlank()) {
                        Text(
                            text = "Will be created as #$previewName",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createCustomChannel(channelNameInput) {
                            showCreateChannelDialog = false
                        }
                    },
                    enabled = previewName.isNotBlank(),
                    modifier = Modifier.testTag("confirm_create_channel_btn")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateChannelDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Rename Custom Channel Dialog (College/Code Owner only)
    if (canManageCurrentChannel) {
        channelToRename?.let { targetChannel ->
            var newNameInput by remember(targetChannel) { mutableStateOf(targetChannel) }
            val normalized = DiscussionViewModel.normalizeChannelName(newNameInput)
            val canRename = normalized.isNotBlank() &&
                !normalized.equals(targetChannel, ignoreCase = true) &&
                !DiscussionViewModel.isProtectedChannel(normalized)

            AlertDialog(
                onDismissRequest = { channelToRename = null },
                title = { Text("Rename #$targetChannel") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Enter a new name for this custom channel. All messages in #$targetChannel will be moved automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = newNameInput,
                            onValueChange = { newNameInput = it.take(DiscussionViewModel.MAX_CHANNEL_NAME_LENGTH) },
                            label = { Text("New Channel Name") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("rename_channel_name_input")
                        )
                        if (normalized.isNotBlank()) {
                            Text(
                                text = "Preview: #$normalized",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.renameCustomChannel(targetChannel, newNameInput) {
                                channelToRename = null
                            }
                        },
                        enabled = canRename && !isManagingChannel,
                        modifier = Modifier.testTag("confirm_rename_channel_btn")
                    ) {
                        Text("Rename")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { channelToRename = null }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }

    // Delete Custom Channel Confirmation Dialog (College/Code Owner only)
    if (canManageCurrentChannel) {
        channelToDelete?.let { targetChannel ->
            var alsoDeleteChannelMessages by remember(targetChannel) { mutableStateOf(false) }

            AlertDialog(
                onDismissRequest = { channelToDelete = null },
                title = { Text("Delete #$targetChannel?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Remove #$targetChannel from this college workspace. Default channels (#General, #exam-prep, #notes-exchange) remain protected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { alsoDeleteChannelMessages = !alsoDeleteChannelMessages },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = alsoDeleteChannelMessages,
                                onCheckedChange = { alsoDeleteChannelMessages = it }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Also permanently delete messages in #$targetChannel",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val toDelete = targetChannel
                            channelToDelete = null
                            viewModel.deleteCustomChannel(toDelete, deleteMyMessages = alsoDeleteChannelMessages)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.testTag("confirm_delete_channel_btn")
                    ) {
                        Text("Delete Channel")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { channelToDelete = null }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }

    // Edit Message Dialog
    messageToEdit?.let { target ->
        var editedText by remember(target.id) { mutableStateOf(target.text) }
        val trimmedEdit = editedText.trim()
        val canSave = trimmedEdit.isNotBlank() &&
            trimmedEdit.length <= DiscussionRepository.MAX_MESSAGE_LENGTH &&
            trimmedEdit != target.text.trim()

        AlertDialog(
            onDismissRequest = { messageToEdit = null },
            title = { Text("Edit Message") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editedText,
                        onValueChange = { editedText = it },
                        label = { Text("Message") },
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_discuss_msg_input")
                    )
                    Text(
                        text = "${trimmedEdit.length}/${DiscussionRepository.MAX_MESSAGE_LENGTH} characters",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.editMessage(target.id, trimmedEdit) {
                            messageToEdit = null
                        }
                    },
                    enabled = canSave,
                    modifier = Modifier.testTag("confirm_edit_discuss_msg_btn")
                ) {
                    Text("Save Changes")
                }
            },
            dismissButton = {
                TextButton(onClick = { messageToEdit = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Delete Message Confirmation Dialog
    messageToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { messageToDelete = null },
            title = { Text("Delete Message?") },
            text = {
                Text("This message will be permanently removed from #$selectedChannel for all peers.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val idToDelete = target.id
                        messageToDelete = null
                        viewModel.deleteMessage(idToDelete)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_discuss_msg_btn")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { messageToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
