package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.FlashcardDeck
import com.example.data.model.FlashcardItem
import java.util.UUID

private data class EditableCardDraft(
    val id: String = "fc_${UUID.randomUUID().toString().take(10)}",
    val front: String = "",
    val back: String = "",
    val hint: String = "",
    val topic: String = "",
    val isMastered: Boolean = false,
    val reviewCount: Int = 0
)

/**
 * Full-screen Material 3 editor dialog for creating a new custom flashcard deck
 * or editing an existing deck (manual or AI-generated) with full Firestore schema parity.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlashcardDeckEditorDialog(
    existingDeck: FlashcardDeck? = null,
    isSaving: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        subject: String,
        courseCode: String,
        cards: List<FlashcardItem>
    ) -> Unit
) {
    val isEditMode = existingDeck != null

    var title by remember(existingDeck?.id) {
        mutableStateOf(existingDeck?.title.orEmpty())
    }
    var subject by remember(existingDeck?.id) {
        mutableStateOf(existingDeck?.subject.orEmpty())
    }
    var courseCode by remember(existingDeck?.id) {
        mutableStateOf(existingDeck?.courseCode.orEmpty())
    }

    val initialDrafts = remember(existingDeck?.id, existingDeck?.cardsJson) {
        val parsed = existingDeck?.cardsJson?.let { FlashcardItem.parseList(it) }.orEmpty()
        if (parsed.isNotEmpty()) {
            parsed.map { card ->
                EditableCardDraft(
                    id = card.id.ifBlank { "fc_${UUID.randomUUID().toString().take(10)}" },
                    front = card.front,
                    back = card.back,
                    hint = card.hint,
                    topic = card.topic,
                    isMastered = card.isMastered,
                    reviewCount = card.reviewCount
                )
            }
        } else {
            listOf(EditableCardDraft())
        }
    }

    val drafts = remember(existingDeck?.id, existingDeck?.cardsJson) {
        mutableStateListOf<EditableCardDraft>().apply {
            addAll(initialDrafts)
        }
    }

    val validCards = drafts.filter { it.front.trim().isNotBlank() && it.back.trim().isNotBlank() }
    val canSave = !isSaving && title.trim().isNotBlank() && validCards.isNotEmpty()

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(enabled = !isSaving) {
            onDismiss()
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = { if (!isSaving) onDismiss() },
                            modifier = Modifier.testTag("flashcard_editor_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Close deck editor"
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = if (isEditMode) "Edit Flashcard Deck" else "Create Custom Deck",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            val countText = "${validCards.size} ${if (validCards.size == 1) "valid card" else "valid cards"}"
                            Text(
                                text = countText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    actions = {
                        FilledTonalButton(
                            onClick = {
                                val items = validCards.map { draft ->
                                    FlashcardItem(
                                        id = draft.id,
                                        front = draft.front.trim(),
                                        back = draft.back.trim(),
                                        hint = draft.hint.trim(),
                                        topic = draft.topic.trim(),
                                        isMastered = draft.isMastered,
                                        reviewCount = draft.reviewCount
                                    )
                                }
                                onSave(
                                    title.trim(),
                                    subject.trim().ifBlank { "General Studies" },
                                    courseCode.trim().uppercase().ifBlank { "GEN" },
                                    items
                                )
                            },
                            enabled = canSave,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("flashcard_editor_top_save_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isEditMode) "Save" else "Create")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "deck_metadata_card") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Style,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Deck Details",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }

                            OutlinedTextField(
                                value = title,
                                onValueChange = { title = it.take(200) },
                                label = { Text("Deck Title *") },
                                placeholder = { Text("e.g., Operating Systems Key Terms") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("flashcard_editor_title_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = subject,
                                    onValueChange = { subject = it.take(100) },
                                    label = { Text("Subject *") },
                                    placeholder = { Text("e.g., Computer Science") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("flashcard_editor_subject_input")
                                )
                                OutlinedTextField(
                                    value = courseCode,
                                    onValueChange = { courseCode = it.take(50) },
                                    label = { Text("Course") },
                                    placeholder = { Text("CS301") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(0.65f)
                                        .testTag("flashcard_editor_course_input")
                                )
                            }
                        }
                    }
                }

                item(key = "cards_section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Flashcards (${drafts.size})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Each card needs a front prompt and back answer.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = { drafts.add(EditableCardDraft(topic = subject.trim())) },
                            modifier = Modifier.testTag("flashcard_editor_add_card_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Card")
                        }
                    }
                }

                itemsIndexed(drafts, key = { _, item -> item.id }) { index, draft ->
                    val isIncomplete = (draft.front.isNotBlank() && draft.back.isBlank()) ||
                        (draft.front.isBlank() && draft.back.isNotBlank())

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("flashcard_editor_card_$index"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isIncomplete) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "Card ${index + 1}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }

                                if (draft.isMastered) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = "Mastered",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.weight(1f))

                                if (index > 0) {
                                    IconButton(
                                        onClick = {
                                            val item = drafts.removeAt(index)
                                            drafts.add(index - 1, item)
                                        },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ArrowUpward,
                                            contentDescription = "Move card up",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (index < drafts.lastIndex) {
                                    IconButton(
                                        onClick = {
                                            val item = drafts.removeAt(index)
                                            drafts.add(index + 1, item)
                                        },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ArrowDownward,
                                            contentDescription = "Move card down",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (drafts.size > 1) {
                                    IconButton(
                                        onClick = { drafts.removeAt(index) },
                                        modifier = Modifier
                                            .size(40.dp)
                                            .testTag("flashcard_editor_remove_card_$index")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Remove card ${index + 1}",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = draft.front,
                                onValueChange = { drafts[index] = draft.copy(front = it) },
                                label = { Text("Front (Question / Term) *") },
                                placeholder = { Text("What is paging in operating systems?") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("flashcard_editor_front_$index")
                            )

                            OutlinedTextField(
                                value = draft.back,
                                onValueChange = { drafts[index] = draft.copy(back = it) },
                                label = { Text("Back (Answer / Definition) *") },
                                placeholder = { Text("A memory management scheme that eliminates the need for contiguous physical memory.") },
                                minLines = 2,
                                maxLines = 5,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("flashcard_editor_back_$index")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = draft.hint,
                                    onValueChange = { drafts[index] = draft.copy(hint = it) },
                                    label = { Text("Hint (Optional)") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("flashcard_editor_hint_$index")
                                )
                                OutlinedTextField(
                                    value = draft.topic,
                                    onValueChange = { drafts[index] = draft.copy(topic = it) },
                                    label = { Text("Topic (Optional)") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(0.85f)
                                        .testTag("flashcard_editor_topic_$index")
                                )
                            }

                            if (isIncomplete) {
                                Text(
                                    text = "Complete both Front and Back to include this card.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                item(key = "editor_footer_actions") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { drafts.add(EditableCardDraft(topic = subject.trim())) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("flashcard_editor_add_another_btn"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Another Card")
                        }

                        Button(
                            onClick = {
                                val items = validCards.map { draft ->
                                    FlashcardItem(
                                        id = draft.id,
                                        front = draft.front.trim(),
                                        back = draft.back.trim(),
                                        hint = draft.hint.trim(),
                                        topic = draft.topic.trim(),
                                        isMastered = draft.isMastered,
                                        reviewCount = draft.reviewCount
                                    )
                                }
                                onSave(
                                    title.trim(),
                                    subject.trim().ifBlank { "General Studies" },
                                    courseCode.trim().uppercase().ifBlank { "GEN" },
                                    items
                                )
                            },
                            enabled = canSave,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("flashcard_editor_save_btn"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isEditMode) {
                                    "Save Deck Changes (${validCards.size} ${if (validCards.size == 1) "card" else "cards"})"
                                } else {
                                    "Create Deck (${validCards.size} ${if (validCards.size == 1) "card" else "cards"})"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
