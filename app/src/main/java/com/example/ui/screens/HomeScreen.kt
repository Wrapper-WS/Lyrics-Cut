package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.formatTime
import com.example.ui.HomeDraftState
import com.example.ui.components.FloatingCircleIconButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricBackground
import com.example.ui.theme.LyricDisabledButton
import com.example.ui.theme.LyricDivider
import com.example.ui.theme.LyricError
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSurfaceSubtle
import com.example.ui.theme.LyricTextMuted
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles

@Composable
fun HomeScreen(
    draft: HomeDraftState,
    onMenuClick: () -> Unit,
    onTitleChange: (String) -> Unit,
    onArtistChange: (String) -> Unit,
    onAudioPicked: (Uri) -> Unit,
    onClearAudio: () -> Unit,
    onStartClick: () -> Unit
) {
    // Open the system file picker prioritizing MP3 audio first
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onAudioPicked(uri)
        }
    }

    val isReady = draft.pickedAudioPath != null &&
        draft.title.isNotBlank() &&
        !draft.isImportingAudio

    val sendBgColor by animateColorAsState(
        targetValue = if (isReady) LyricAccent else LyricDisabledButton,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "home_send_bg"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LyricBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top-left floating menu button
        FloatingCircleIconButton(
            icon = Icons.Outlined.Menu,
            contentDescription = stringResource(R.string.home_menu_cd),
            onClick = onMenuClick,
            testTag = "home_menu_button",
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = 12.dp)
        )

        // Centered heading
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp)
                .padding(bottom = 170.dp)
        ) {
            Text(
                text = stringResource(R.string.home_greeting),
                style = LyricTextStyles.greeting,
                color = LyricTextPrimary,
                textAlign = TextAlign.Center
            )
        }

        // Bottom floating input card (moves up smoothly with keyboard via imePadding)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            if (draft.importError != null) {
                Text(
                    text = draft.importError,
                    style = LyricTextStyles.smallMedium,
                    color = LyricError,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 8.dp, start = 8.dp, end = 8.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = LyricSurface,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                    // Song title field
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        if (draft.title.isEmpty()) {
                            Text(
                                text = stringResource(R.string.home_song_title_hint),
                                style = LyricTextStyles.uiRegular,
                                color = LyricTextMuted
                            )
                        }
                        BasicTextField(
                            value = draft.title,
                            onValueChange = onTitleChange,
                            singleLine = true,
                            textStyle = LyricTextStyles.uiRegular.copy(color = LyricTextPrimary),
                            cursorBrush = SolidColor(LyricAccent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_song_title_input")
                        )
                    }

                    HorizontalDivider(thickness = 0.8.dp, color = LyricDivider)

                    // Artist field
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        if (draft.artist.isEmpty()) {
                            Text(
                                text = stringResource(R.string.home_artist_hint),
                                style = LyricTextStyles.uiRegular,
                                color = LyricTextMuted
                            )
                        }
                        BasicTextField(
                            value = draft.artist,
                            onValueChange = onArtistChange,
                            singleLine = true,
                            textStyle = LyricTextStyles.uiRegular.copy(color = LyricTextPrimary),
                            cursorBrush = SolidColor(LyricAccent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_artist_input")
                        )
                    }

                    HorizontalDivider(thickness = 0.8.dp, color = LyricDivider)

                    // Add your song + round send button row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .clickable(
                                    enabled = !draft.isImportingAudio,
                                    onClick = {
                                        audioPicker.launch(arrayOf("audio/mpeg", "audio/mp3", "audio/*"))
                                    }
                                )
                                .testTag("home_add_song_button")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(LyricSurfaceSubtle)
                            ) {
                                when {
                                    draft.isImportingAudio -> {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = LyricAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    draft.pickedAudioPath != null -> {
                                        Icon(
                                            imageVector = Icons.Outlined.MusicNote,
                                            contentDescription = stringResource(R.string.home_add_song_cd),
                                            tint = LyricAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    else -> {
                                        Icon(
                                            imageVector = Icons.Outlined.Add,
                                            contentDescription = stringResource(R.string.home_add_song_cd),
                                            tint = LyricTextPrimary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = draft.pickedFileName ?: stringResource(R.string.home_add_song),
                                    style = if (draft.pickedFileName != null) {
                                        LyricTextStyles.uiMedium
                                    } else {
                                        LyricTextStyles.uiRegular
                                    },
                                    color = if (draft.pickedFileName != null) {
                                        LyricTextPrimary
                                    } else {
                                        LyricTextSecondary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (draft.pickedFileName != null && draft.pickedDurationMs > 0L) {
                                    Text(
                                        text = formatTime(draft.pickedDurationMs),
                                        style = LyricTextStyles.smallRegular,
                                        color = LyricTextSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        if (draft.pickedAudioPath != null && !draft.isImportingAudio) {
                            IconButton(
                                onClick = onClearAudio,
                                modifier = Modifier.testTag("home_clear_audio_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.home_change_song),
                                    tint = LyricTextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(sendBgColor)
                                .clickable(enabled = isReady, onClick = onStartClick)
                                .testTag("home_start_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowUpward,
                                contentDescription = stringResource(R.string.home_start_cd),
                                tint = if (isReady) Color.White else LyricTextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
