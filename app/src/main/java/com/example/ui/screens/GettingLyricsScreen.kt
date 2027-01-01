package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.GettingLyricsProgress
import com.example.data.StepStatus
import com.example.ui.components.FloatingCircleIconButton
import com.example.ui.components.PillPrimaryButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricBackground
import com.example.ui.theme.LyricDivider
import com.example.ui.theme.LyricError
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSurfaceSubtle
import com.example.ui.theme.LyricTextMuted
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles

@Composable
fun GettingLyricsScreen(
    songTitle: String,
    progress: GettingLyricsProgress,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onPasteLyrics: (String) -> Unit,
    onContinueAnyway: () -> Unit
) {
    BackHandler(onBack = onClose)
    var showPasteDialog by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "note_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (progress.errorMessage == null) 1.07f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1050, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .background(LyricBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        // Top bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        ) {
            FloatingCircleIconButton(
                icon = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.getting_close_cd),
                onClick = onClose,
                testTag = "getting_close_button",
                modifier = Modifier.align(Alignment.CenterStart)
            )
            Text(
                text = songTitle,
                style = LyricTextStyles.topBarTitle,
                color = LyricTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 60.dp)
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // Large pulsing accent circle with note icon
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .scale(pulseScale)
                .size(120.dp)
                .clip(CircleShape)
                .background(LyricAccent)
        ) {
            Icon(
                imageVector = Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(46.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = progress.errorTitle ?: stringResource(R.string.getting_heading),
            style = LyricTextStyles.screenHeading,
            color = LyricTextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(24.dp))

        // 4-step checklist card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = LyricSurface,
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp)
            ) {
                ChecklistRow(stringResource(R.string.step_song_added), progress.songAdded)
                ChecklistRow(stringResource(R.string.step_looking_online), progress.lookingOnline)
                ChecklistRow(stringResource(R.string.step_matching_words), progress.matchingWords)
                ChecklistRow(stringResource(R.string.step_building_preview), progress.buildingPreview)
            }
        }

        if (progress.errorMessage == null && !progress.statusNote.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = progress.statusNote,
                style = LyricTextStyles.helpText,
                color = LyricTextSecondary,
                textAlign = TextAlign.Center
            )
        }

        if (progress.errorMessage != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = progress.errorMessage,
                style = LyricTextStyles.helpText,
                color = LyricTextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .padding(horizontal = 8.dp)
            )
            Spacer(modifier = Modifier.height(20.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
            ) {
                if (progress.needsApiKey) {
                    PillPrimaryButton(
                        text = stringResource(R.string.getting_open_settings),
                        onClick = onOpenSettings,
                        testTag = "getting_open_settings_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (progress.allowRetry) {
                    PillPrimaryButton(
                        text = stringResource(R.string.getting_try_again),
                        onClick = onRetry,
                        containerColor = if (progress.needsApiKey) LyricSurface else LyricAccent,
                        contentColor = if (progress.needsApiKey) LyricTextPrimary else Color.White,
                        testTag = "getting_retry_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (progress.allowPasteLyrics) {
                    PillPrimaryButton(
                        text = stringResource(R.string.getting_paste_lyrics),
                        onClick = { showPasteDialog = true },
                        containerColor = LyricSurface,
                        contentColor = LyricTextPrimary,
                        testTag = "getting_paste_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (progress.canContinueWithPartial) {
                    TextButton(
                        onClick = onContinueAnyway,
                        colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("getting_continue_button")
                    ) {
                        Text(
                            text = stringResource(R.string.getting_continue),
                            style = LyricTextStyles.uiMedium
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1.2f))
    }

    if (showPasteDialog) {
        PasteLyricsDialog(
            onDismiss = { showPasteDialog = false },
            onSubmit = { text ->
                showPasteDialog = false
                onPasteLyrics(text)
            }
        )
    }
}

@Composable
private fun ChecklistRow(label: String, status: StepStatus) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(24.dp)
        ) {
            when (status) {
                StepStatus.DONE -> {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = LyricAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                StepStatus.ACTIVE -> {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(LyricAccent)
                    )
                }
                StepStatus.PENDING -> {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .border(1.4.dp, LyricAccent.copy(alpha = 0.7f), CircleShape)
                    )
                }
                StepStatus.ERROR -> {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(LyricError)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = LyricTextStyles.uiRegular,
            color = when (status) {
                StepStatus.PENDING -> LyricTextSecondary
                StepStatus.ERROR -> LyricError
                else -> LyricTextPrimary
            }
        )
    }
}

@Composable
private fun PasteLyricsDialog(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LyricSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = stringResource(R.string.getting_paste_dialog_title),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary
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
                        .height(200.dp)
                        .testTag("paste_lyrics_input")
                )
                Spacer(modifier = Modifier.height(18.dp))
                PillPrimaryButton(
                    text = stringResource(R.string.getting_paste_use_lines),
                    onClick = { onSubmit(text) },
                    enabled = text.isNotBlank(),
                    testTag = "paste_lyrics_submit",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .height(48.dp)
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
