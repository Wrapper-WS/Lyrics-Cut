package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.VideoProject
import com.example.data.suggestedPostCaption
import com.example.media.VideoShareHelper
import com.example.ui.components.FloatingCircleIconButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricBackground
import com.example.ui.theme.LyricDivider
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSurfaceSubtle
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles

@Composable
fun YourPostScreen(
    project: VideoProject,
    onPostDetailsChange: (caption: String, description: String) -> Unit,
    onSendToMetricool: (caption: String, description: String) -> Unit,
    onShareToAnotherApp: (caption: String, description: String) -> Unit,
    onDone: (caption: String, description: String) -> Unit
) {
    val context = LocalContext.current
    val installedApps = remember(context) { VideoShareHelper.detectInstalledApps(context) }

    val initialCaption = remember(project.id) {
        project.caption.ifBlank { suggestedPostCaption(project.title, project.artist) }
    }
    var caption by remember(project.id) { mutableStateOf(initialCaption) }
    var description by remember(project.id) { mutableStateOf(project.description) }
    var showCopiedHint by remember(project.id) { mutableStateOf(false) }

    BackHandler { onDone(caption, description) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = LyricAccent,
        unfocusedBorderColor = LyricDivider,
        focusedContainerColor = LyricSurfaceSubtle,
        unfocusedContainerColor = LyricSurfaceSubtle,
        focusedLabelColor = LyricAccent,
        unfocusedLabelColor = LyricTextSecondary
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LyricBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 20.dp)
        ) {
            // Top bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 12.dp)
            ) {
                FloatingCircleIconButton(
                    icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.fix_back_cd),
                    onClick = { onDone(caption, description) },
                    testTag = "your_post_back_button"
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.post_screen_title),
                    style = LyricTextStyles.topBarTitle,
                    color = LyricTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Scrollable form + actions
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp)
            ) {
                // Saved video summary card
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = LyricSurface,
                    shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = LyricAccent,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = project.title,
                                    style = LyricTextStyles.uiSemiBold,
                                    color = LyricTextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (project.artist.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = project.artist,
                                        style = LyricTextStyles.smallRegular,
                                        color = LyricTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.post_ready_subtitle),
                            style = LyricTextStyles.smallRegular,
                            color = LyricTextSecondary
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (installedApps.metricoolInstalled) {
                                stringResource(R.string.post_metricool_detected)
                            } else {
                                stringResource(R.string.post_metricool_missing_hint)
                            },
                            style = LyricTextStyles.smallRegular,
                            color = if (installedApps.metricoolInstalled) LyricAccent else LyricTextSecondary
                        )

                        if (installedApps.otherInstalledLabels.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(
                                    R.string.post_apps_found_prefix,
                                    installedApps.otherInstalledLabels.joinToString(", ")
                                ),
                                style = LyricTextStyles.smallRegular,
                                color = LyricTextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Caption & Description card
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = LyricSurface,
                    shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        OutlinedTextField(
                            value = caption,
                            onValueChange = { next ->
                                caption = next
                                onPostDetailsChange(next, description)
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.post_caption_label),
                                    style = LyricTextStyles.smallRegular
                                )
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.post_caption_hint),
                                    style = LyricTextStyles.uiRegular,
                                    color = LyricTextSecondary
                                )
                            },
                            minLines = 2,
                            maxLines = 4,
                            textStyle = LyricTextStyles.uiRegular.copy(color = LyricTextPrimary),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("post_caption_input")
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        OutlinedTextField(
                            value = description,
                            onValueChange = { next ->
                                description = next
                                onPostDetailsChange(caption, next)
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.post_description_label),
                                    style = LyricTextStyles.smallRegular
                                )
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.post_description_hint),
                                    style = LyricTextStyles.uiRegular,
                                    color = LyricTextSecondary
                                )
                            },
                            minLines = 3,
                            maxLines = 6,
                            textStyle = LyricTextStyles.uiRegular.copy(color = LyricTextPrimary),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("post_description_input")
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.post_clipboard_helper),
                            style = LyricTextStyles.smallRegular,
                            color = LyricTextSecondary
                        )
                    }
                }

                AnimatedVisibility(visible = showCopiedHint) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LyricAccent.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .testTag("post_copied_hint")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = LyricAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.post_toast_caption_copied),
                                style = LyricTextStyles.smallRegular,
                                color = LyricTextPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Main button: Send to Metricool
                Button(
                    onClick = {
                        if (caption.isNotBlank() || description.isNotBlank()) {
                            showCopiedHint = true
                        }
                        onSendToMetricool(caption, description)
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LyricAccent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("send_to_metricool_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.post_send_metricool),
                        style = LyricTextStyles.uiSemiBold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Second button: Share to another app
                OutlinedButton(
                    onClick = {
                        if (caption.isNotBlank() || description.isNotBlank()) {
                            showCopiedHint = true
                        }
                        onShareToAnotherApp(caption, description)
                    },
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, LyricDivider),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = LyricSurface,
                        contentColor = LyricTextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("share_another_app_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.post_share_other),
                        style = LyricTextStyles.uiMedium
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Done button
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = { onDone(caption, description) },
                        colors = ButtonDefaults.textButtonColors(contentColor = LyricTextSecondary),
                        modifier = Modifier
                            .height(48.dp)
                            .padding(horizontal = 16.dp)
                            .testTag("your_post_done_button")
                    ) {
                        Text(
                            text = stringResource(R.string.post_done),
                            style = LyricTextStyles.uiMedium
                        )
                    }
                }
            }
        }
    }
}
