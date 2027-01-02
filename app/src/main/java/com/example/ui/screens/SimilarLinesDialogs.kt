package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.LyricLine
import com.example.data.SimilarChangeSuggestion
import com.example.data.SimilarChangeType
import com.example.data.SimilarLineMatch
import com.example.ui.components.PillPrimaryButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricAccentSoft
import com.example.ui.theme.LyricDivider
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSurfaceSubtle
import com.example.ui.theme.LyricTextMuted
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles

@Composable
internal fun SimilarLinesReviewDialog(
    suggestion: SimilarChangeSuggestion,
    onDismiss: () -> Unit,
    onPlayRange: (Long, Long) -> Unit,
    onApplySelected: (Set<String>) -> Unit
) {
    var selectedIds by remember(suggestion.id) {
        mutableStateOf(
            suggestion.matches
                .filter { it.defaultSelected }
                .map { it.id }
                .toSet()
        )
    }

    val helperText = if (suggestion.changeType == SimilarChangeType.TIMING_NUDGE) {
        stringResource(R.string.fix_similar_dialog_timing_helper)
    } else {
        stringResource(R.string.fix_similar_dialog_helper)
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
                .widthIn(max = 460.dp)
                .padding(horizontal = 18.dp, vertical = 24.dp)
                .testTag("similar_review_dialog")
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.fix_similar_dialog_title),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = helperText,
                    style = LyricTextStyles.helpText.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    color = LyricTextSecondary
                )

                Spacer(modifier = Modifier.height(14.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(suggestion.matches, key = { it.id }) { match ->
                        val isChecked = match.id in selectedIds
                        SimilarMatchRow(
                            match = match,
                            checked = isChecked,
                            onToggle = {
                                selectedIds = if (isChecked) {
                                    selectedIds - match.id
                                } else {
                                    selectedIds + match.id
                                }
                            },
                            onPlay = { onPlayRange(match.playStartMs, match.playEndMs) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val applyLabel = if (selectedIds.isEmpty()) {
                    stringResource(R.string.fix_similar_apply)
                } else {
                    stringResource(R.string.fix_similar_apply_count, selectedIds.size)
                }
                PillPrimaryButton(
                    text = applyLabel,
                    onClick = { onApplySelected(selectedIds) },
                    enabled = selectedIds.isNotEmpty(),
                    testTag = "similar_apply_button",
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
                            .testTag("similar_cancel_button")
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
private fun SimilarMatchRow(
    match: SimilarLineMatch,
    checked: Boolean,
    onToggle: () -> Unit,
    onPlay: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (checked) LyricAccentSoft else LyricSurfaceSubtle,
        border = if (checked) BorderStroke(1.dp, LyricAccent.copy(alpha = 0.45f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onToggle)
            .testTag("similar_match_row_${match.id}")
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Checkbox (48dp touch target)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggle)
                        .testTag("similar_match_check_${match.id}")
                ) {
                    Icon(
                        imageVector = if (checked) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (checked) LyricAccent else LyricTextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = match.beforeTimeLabel,
                            style = LyricTextStyles.smallMedium.copy(
                                fontSize = 11.5.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = LyricTextPrimary
                        )
                        Surface(
                            shape = CircleShape,
                            color = if (match.isExact) LyricAccent.copy(alpha = 0.14f) else LyricSurface
                        ) {
                            Text(
                                text = stringResource(
                                    if (match.isExact) R.string.fix_similar_exact else R.string.fix_similar_close
                                ),
                                style = LyricTextStyles.smallMedium.copy(fontSize = 10.5.sp),
                                color = if (match.isExact) LyricAccent else LyricTextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (match.beforeTimeLabel != match.afterTimeLabel) {
                        Text(
                            text = "${match.beforeTimeLabel}  →  ${match.afterTimeLabel}",
                            style = LyricTextStyles.smallRegular.copy(
                                fontSize = 11.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = LyricAccent
                        )
                    }
                }

                // Play button (48dp touch target)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onPlay)
                        .testTag("similar_match_play_${match.id}")
                ) {
                    Surface(
                        shape = CircleShape,
                        color = LyricSurface,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = stringResource(R.string.fix_similar_play_cd),
                                tint = LyricAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.fix_similar_now),
                        style = LyricTextStyles.smallMedium.copy(fontSize = 11.sp),
                        color = LyricTextMuted,
                        modifier = Modifier.width(38.dp)
                    )
                    Text(
                        text = match.beforeText,
                        style = LyricTextStyles.smallRegular.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                        color = LyricTextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider(color = LyricDivider, thickness = 0.75.dp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.fix_similar_after),
                        style = LyricTextStyles.smallMedium.copy(fontSize = 11.sp),
                        color = LyricAccent,
                        modifier = Modifier.width(38.dp)
                    )
                    Text(
                        text = match.afterText,
                        style = LyricTextStyles.smallMedium.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = LyricTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
internal fun UseThisWordingDialog(
    selectedLines: List<LyricLine>,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    val distinctOptions = remember(selectedLines) {
        selectedLines.map { it.originalText.trim() }.filter { it.isNotEmpty() }.distinct()
    }
    var chosenText by remember(selectedLines) {
        mutableStateOf(distinctOptions.firstOrNull().orEmpty())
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
                .testTag("use_wording_dialog")
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = stringResource(R.string.fix_use_wording_title),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.fix_use_wording_helper, selectedLines.size),
                    style = LyricTextStyles.helpText.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    color = LyricTextSecondary
                )

                if (distinctOptions.size >= 2) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        distinctOptions.take(4).forEachIndexed { idx, option ->
                            val isSelected = chosenText.trim() == option
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) LyricAccentSoft else LyricSurfaceSubtle,
                                border = if (isSelected) BorderStroke(1.2.dp, LyricAccent) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { chosenText = option }
                                    .testTag("use_wording_option_$idx")
                            ) {
                                Text(
                                    text = option,
                                    style = LyricTextStyles.smallMedium.copy(fontSize = 13.sp),
                                    color = if (isSelected) LyricAccent else LyricTextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.fix_use_wording_field_label),
                    style = LyricTextStyles.smallMedium,
                    color = LyricTextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = chosenText,
                    onValueChange = { chosenText = it },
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
                        .testTag("use_wording_input")
                )

                Spacer(modifier = Modifier.height(18.dp))
                PillPrimaryButton(
                    text = stringResource(R.string.fix_use_wording_apply, selectedLines.size),
                    onClick = { onApply(chosenText) },
                    enabled = chosenText.isNotBlank(),
                    testTag = "use_wording_apply_button",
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
                            .testTag("use_wording_cancel_button")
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
