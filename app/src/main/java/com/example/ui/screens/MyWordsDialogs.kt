package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.MyWordEntry
import com.example.ui.components.PillPrimaryButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricDivider
import com.example.ui.theme.LyricError
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSurfaceSubtle
import com.example.ui.theme.LyricTextMuted
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles

@Composable
internal fun MyWordsDialog(
    entries: List<MyWordEntry>,
    onDismiss: () -> Unit,
    onSaveEntry: (heard: String, correct: String, existingId: String?) -> Unit,
    onDeleteEntry: (String) -> Unit
) {
    var editingEntry by remember { mutableStateOf<MyWordEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LyricSurface,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .padding(horizontal = 18.dp, vertical = 24.dp)
                .testTag("my_words_dialog")
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = stringResource(R.string.settings_my_words),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.settings_my_words_helper),
                    style = LyricTextStyles.helpText.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    color = LyricTextSecondary
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (entries.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = LyricSurfaceSubtle,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.settings_my_words_empty_body),
                            style = LyricTextStyles.helpText,
                            color = LyricTextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 24.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                    ) {
                        items(entries, key = { it.id }) { entry ->
                            MyWordRow(
                                entry = entry,
                                onEdit = { editingEntry = entry },
                                onDelete = { onDeleteEntry(entry.id) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                PillPrimaryButton(
                    text = stringResource(R.string.settings_my_words_add),
                    onClick = { showAddDialog = true },
                    testTag = "my_words_add_button",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("my_words_close_button")
                    ) {
                        Text(
                            text = stringResource(R.string.settings_key_help_close),
                            style = LyricTextStyles.uiRegular,
                            color = LyricTextSecondary
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        EditMyWordDialog(
            initialHeard = "",
            initialCorrect = "",
            isEdit = false,
            onDismiss = { showAddDialog = false },
            onSave = { heard, correct ->
                onSaveEntry(heard, correct, null)
                showAddDialog = false
            }
        )
    }

    editingEntry?.let { target ->
        EditMyWordDialog(
            initialHeard = target.heardText,
            initialCorrect = target.correctText,
            isEdit = true,
            onDismiss = { editingEntry = null },
            onSave = { heard, correct ->
                onSaveEntry(heard, correct, target.id)
                editingEntry = null
            }
        )
    }
}

@Composable
private fun MyWordRow(
    entry: MyWordEntry,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = LyricSurfaceSubtle,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onEdit)
            .testTag("my_word_row_${entry.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.heardText,
                    style = LyricTextStyles.smallRegular.copy(fontSize = 12.5.sp),
                    color = LyricTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "→ ${entry.correctText}",
                    style = LyricTextStyles.uiSemiBold.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = LyricTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onEdit)
                    .testTag("my_word_edit_${entry.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.settings_my_words_edit_cd, entry.heardText),
                    tint = LyricAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete)
                    .testTag("my_word_delete_${entry.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.settings_my_words_delete_cd, entry.heardText),
                    tint = LyricError,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun EditMyWordDialog(
    initialHeard: String,
    initialCorrect: String,
    isEdit: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var heard by remember(initialHeard) { mutableStateOf(initialHeard) }
    var correct by remember(initialCorrect) { mutableStateOf(initialCorrect) }
    val canSave = heard.isNotBlank() && correct.isNotBlank()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LyricSurface,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .padding(horizontal = 20.dp)
                .testTag("edit_my_word_dialog")
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = stringResource(
                        if (isEdit) R.string.settings_my_words_edit_title else R.string.settings_my_words_add
                    ),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.settings_my_words_heard_label),
                    style = LyricTextStyles.smallMedium,
                    color = LyricTextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = heard,
                    onValueChange = { heard = it },
                    singleLine = true,
                    textStyle = LyricTextStyles.uiRegular.copy(color = LyricTextPrimary),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LyricAccent,
                        unfocusedBorderColor = LyricDivider,
                        focusedContainerColor = LyricSurfaceSubtle,
                        unfocusedContainerColor = LyricSurfaceSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("my_word_heard_input")
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_my_words_correct_label),
                    style = LyricTextStyles.smallMedium,
                    color = LyricTextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = correct,
                    onValueChange = { correct = it },
                    singleLine = true,
                    textStyle = LyricTextStyles.uiRegular.copy(color = LyricTextPrimary),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LyricAccent,
                        unfocusedBorderColor = LyricDivider,
                        focusedContainerColor = LyricSurfaceSubtle,
                        unfocusedContainerColor = LyricSurfaceSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("my_word_correct_input")
                )
                Spacer(modifier = Modifier.height(18.dp))
                PillPrimaryButton(
                    text = stringResource(R.string.fix_save),
                    onClick = { onSave(heard.trim(), correct.trim()) },
                    enabled = canSave,
                    testTag = "my_word_save_button",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.fix_cancel),
                            style = LyricTextStyles.uiRegular,
                            color = LyricTextSecondary
                        )
                    }
                }
            }
        }
    }
}
