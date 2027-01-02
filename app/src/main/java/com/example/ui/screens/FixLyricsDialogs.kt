package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.VerticalAlignCenter
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.LyricLine
import com.example.data.formatTime
import com.example.data.formatTimeTenths
import com.example.ui.components.LyricToggleSwitch
import com.example.ui.components.PillPrimaryButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricAccentSoft
import com.example.ui.theme.LyricDivider
import com.example.ui.theme.LyricError
import com.example.ui.theme.LyricErrorSoft
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSurfaceSubtle
import com.example.ui.theme.LyricTextMuted
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles
import kotlin.math.min
import kotlin.math.roundToLong

@Composable
internal fun ChangeTimingDialog(
    line: LyricLine,
    isEndTime: Boolean,
    onDismiss: () -> Unit,
    onShift: (Long, Boolean) -> Unit,
    onSetToNow: (Boolean) -> Unit,
    onPlayLine: () -> Unit
) {
    var moveFollowing by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = LyricSurface,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .padding(horizontal = 20.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 26.dp)
            ) {
                Text(
                    text = if (isEndTime) {
                        stringResource(R.string.timing_end_title)
                    } else {
                        stringResource(R.string.timing_title)
                    },
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "\"${line.originalText}\"",
                    style = LyricTextStyles.helpText,
                    color = LyricTextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isEndTime) {
                        stringResource(R.string.timing_ends_at, formatTimeTenths(line.endMs))
                    } else {
                        stringResource(R.string.timing_starts_at, formatTimeTenths(line.startMs))
                    },
                    style = LyricTextStyles.helpText,
                    color = LyricTextSecondary
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TimingNudgeButton(
                        label = stringResource(R.string.timing_much_sooner),
                        onClick = { onShift(-500L, moveFollowing) },
                        testTag = "timing_much_sooner",
                        modifier = Modifier.weight(1f)
                    )
                    TimingNudgeButton(
                        label = stringResource(R.string.timing_much_later),
                        onClick = { onShift(500L, moveFollowing) },
                        testTag = "timing_much_later",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TimingNudgeButton(
                        label = stringResource(R.string.timing_bit_sooner),
                        onClick = { onShift(-100L, moveFollowing) },
                        testTag = "timing_bit_sooner",
                        modifier = Modifier.weight(1f)
                    )
                    TimingNudgeButton(
                        label = stringResource(R.string.timing_bit_later),
                        onClick = { onShift(100L, moveFollowing) },
                        testTag = "timing_bit_later",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                TimingNudgeButton(
                    label = if (isEndTime) {
                        stringResource(R.string.timing_end_now)
                    } else {
                        stringResource(R.string.timing_start_now)
                    },
                    onClick = { onSetToNow(moveFollowing) },
                    testTag = "timing_set_now",
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))

                TextButton(
                    onClick = onPlayLine,
                    colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("timing_play_line")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.timing_play_line),
                        style = LyricTextStyles.uiMedium
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.timing_move_following),
                        style = LyricTextStyles.uiRegular,
                        color = LyricTextPrimary
                    )
                    LyricToggleSwitch(
                        checked = moveFollowing,
                        onCheckedChange = { moveFollowing = it },
                        checkedColor = LyricAccent,
                        testTag = "timing_move_following_switch"
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                PillPrimaryButton(
                    text = stringResource(R.string.timing_done),
                    onClick = onDismiss,
                    testTag = "timing_done_button",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun TimingNudgeButton(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = LyricSurfaceSubtle,
        modifier = modifier
            .height(48.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Text(
                text = label,
                style = LyricTextStyles.uiRegular,
                color = LyricTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun EditLineDialog(
    line: LyricLine,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onDelete: () -> Unit
) {
    var original by remember(line.id) { mutableStateOf(line.originalText) }
    var english by remember(line.id) { mutableStateOf(line.englishText) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LyricSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = stringResource(R.string.fix_edit_line_title),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.fix_original_label),
                    style = LyricTextStyles.smallMedium,
                    color = LyricTextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = original,
                    onValueChange = { original = it },
                    textStyle = LyricTextStyles.lyricLine.copy(color = LyricTextPrimary),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LyricAccent,
                        unfocusedBorderColor = LyricDivider,
                        focusedContainerColor = LyricSurfaceSubtle,
                        unfocusedContainerColor = LyricSurfaceSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_line_original_input")
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.fix_english_label),
                    style = LyricTextStyles.smallMedium,
                    color = LyricTextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = english,
                    onValueChange = { english = it },
                    textStyle = LyricTextStyles.lyricLine.copy(color = LyricTextPrimary),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LyricAccent,
                        unfocusedBorderColor = LyricDivider,
                        focusedContainerColor = LyricSurfaceSubtle,
                        unfocusedContainerColor = LyricSurfaceSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_line_english_input")
                )
                Spacer(modifier = Modifier.height(18.dp))
                PillPrimaryButton(
                    text = stringResource(R.string.fix_save),
                    onClick = { onSave(original, english) },
                    enabled = original.isNotBlank(),
                    testTag = "edit_line_save_button",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = LyricError),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("edit_line_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.fix_delete_line),
                            style = LyricTextStyles.uiRegular
                        )
                    }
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

@Composable
internal fun LineActionsDialog(
    line: LyricLine,
    canSplit: Boolean,
    canJoinNext: Boolean,
    onDismiss: () -> Unit,
    onAddBelow: () -> Unit,
    onSplit: () -> Unit,
    onJoinNext: () -> Unit,
    onDelete: () -> Unit
) {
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
                .widthIn(max = 400.dp)
                .padding(horizontal = 24.dp)
        ) {
            Column(
                modifier = Modifier.padding(vertical = 20.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                ) {
                    Text(
                        text = stringResource(R.string.fix_actions_title),
                        style = LyricTextStyles.topBarTitle,
                        color = LyricTextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "\"${line.originalText}\"",
                        style = LyricTextStyles.helpText,
                        color = LyricTextSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = LyricDivider, thickness = 1.dp)

                LineActionRow(
                    icon = Icons.Outlined.Add,
                    label = stringResource(R.string.fix_action_add_below),
                    subtitle = null,
                    enabled = true,
                    tint = LyricTextPrimary,
                    onClick = onAddBelow,
                    testTag = "line_action_add_below"
                )
                HorizontalDivider(color = LyricDivider, thickness = 1.dp)
                LineActionRow(
                    icon = Icons.Outlined.ContentCut,
                    label = stringResource(R.string.fix_action_split),
                    subtitle = if (canSplit) null else stringResource(R.string.fix_action_split_sub),
                    enabled = canSplit,
                    tint = LyricTextPrimary,
                    onClick = onSplit,
                    testTag = "line_action_split"
                )
                HorizontalDivider(color = LyricDivider, thickness = 1.dp)
                LineActionRow(
                    icon = Icons.Outlined.VerticalAlignCenter,
                    label = stringResource(R.string.fix_action_join),
                    subtitle = if (canJoinNext) null else stringResource(R.string.fix_action_join_sub),
                    enabled = canJoinNext,
                    tint = LyricTextPrimary,
                    onClick = onJoinNext,
                    testTag = "line_action_join"
                )
                HorizontalDivider(color = LyricDivider, thickness = 1.dp)
                LineActionRow(
                    icon = Icons.Outlined.Delete,
                    label = stringResource(R.string.fix_action_delete),
                    subtitle = null,
                    enabled = true,
                    tint = LyricError,
                    iconBg = LyricErrorSoft,
                    onClick = onDelete,
                    testTag = "line_action_delete"
                )

                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("line_action_cancel")
                    ) {
                        Text(
                            text = stringResource(R.string.fix_cancel),
                            style = LyricTextStyles.uiMedium,
                            color = LyricTextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LineActionRow(
    icon: ImageVector,
    label: String,
    subtitle: String?,
    enabled: Boolean,
    tint: Color,
    iconBg: Color = LyricSurfaceSubtle,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconBg)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = LyricTextStyles.uiMedium,
                color = tint
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = LyricTextStyles.smallRegular,
                    color = LyricTextMuted
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SplitLineDialog(
    line: LyricLine,
    onDismiss: () -> Unit,
    onConfirmSplit: (Int) -> Unit
) {
    val words = remember(line.id, line.originalText) {
        line.originalText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    }
    var splitAfterIndex by remember(line.id) {
        mutableIntStateOf((words.size / 2).coerceIn(1, (words.size - 1).coerceAtLeast(1)))
    }

    val firstPart = words.take(splitAfterIndex).joinToString(" ")
    val secondPart = words.drop(splitAfterIndex).joinToString(" ")
    val ratio = if (words.isNotEmpty()) splitAfterIndex.toFloat() / words.size.toFloat() else 0.5f
    val duration = (line.endMs - line.startMs).coerceAtLeast(200L)
    val minPart = min(500L, duration / 2L)
    val splitTimeMs = (line.startMs + (duration * ratio).roundToLong())
        .coerceIn(line.startMs + minPart, line.endMs - minPart)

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
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp)
            ) {
                Text(
                    text = stringResource(R.string.fix_split_title),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.fix_split_helper),
                    style = LyricTextStyles.helpText,
                    color = LyricTextSecondary
                )

                Spacer(modifier = Modifier.height(16.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    words.forEachIndexed { index, word ->
                        val isSecondHalf = index >= splitAfterIndex
                        val canPickAsStartOfSecond = index in 1 until words.size
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSecondHalf) LyricAccentSoft else LyricSurfaceSubtle,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = canPickAsStartOfSecond) {
                                    splitAfterIndex = index
                                }
                                .testTag("split_word_$index")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .padding(horizontal = 14.dp, vertical = 14.dp)
                            ) {
                                Text(
                                    text = word,
                                    style = LyricTextStyles.uiRegular,
                                    color = if (isSecondHalf) LyricAccent else LyricTextPrimary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = LyricSurfaceSubtle,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatTime(line.startMs),
                                style = LyricTextStyles.smallMedium,
                                color = LyricTextMuted
                            )
                            Text(
                                text = firstPart,
                                style = LyricTextStyles.lyricLine,
                                color = LyricTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(color = LyricDivider, thickness = 1.dp)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatTime(splitTimeMs),
                                style = LyricTextStyles.smallMedium,
                                color = LyricAccent
                            )
                            Text(
                                text = secondPart,
                                style = LyricTextStyles.lyricLine,
                                color = LyricAccent,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                PillPrimaryButton(
                    text = stringResource(R.string.fix_split_confirm),
                    onClick = { onConfirmSplit(splitAfterIndex) },
                    enabled = words.size >= 2,
                    testTag = "split_confirm_button",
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

@Composable
internal fun PasteCorrectLyricsDialog(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    val validLineCount = remember(text) {
        text.lineSequence()
            .map { it.trim() }
            .count { it.isNotBlank() && !it.startsWith("[") }
    }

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
                .widthIn(max = 440.dp)
                .padding(horizontal = 20.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = stringResource(R.string.fix_paste_correct),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.fix_paste_dialog_helper),
                    style = LyricTextStyles.helpText,
                    color = LyricTextSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.getting_paste_dialog_hint),
                            style = LyricTextStyles.uiRegular,
                            color = LyricTextMuted
                        )
                    },
                    textStyle = LyricTextStyles.lyricLine.copy(color = LyricTextPrimary),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LyricAccent,
                        unfocusedBorderColor = LyricDivider,
                        focusedContainerColor = LyricSurfaceSubtle,
                        unfocusedContainerColor = LyricSurfaceSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .testTag("fix_paste_input")
                )
                if (validLineCount > 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (validLineCount == 1) {
                            stringResource(R.string.fix_paste_lines_ready_one)
                        } else {
                            stringResource(R.string.fix_paste_lines_ready_many, validLineCount)
                        },
                        style = LyricTextStyles.smallMedium,
                        color = LyricAccent
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                PillPrimaryButton(
                    text = stringResource(R.string.getting_paste_use_lines),
                    onClick = { onSubmit(text) },
                    enabled = validLineCount > 0,
                    testTag = "fix_paste_submit",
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
                            .testTag("fix_paste_cancel")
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
