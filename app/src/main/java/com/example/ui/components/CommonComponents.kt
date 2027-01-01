package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.LyricDisplayMode
import com.example.data.LyricLine
import com.example.data.VideoStyle
import com.example.media.LyricVideoRenderer
import com.example.media.VideoRenderSpec
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricDisabledButton
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSwitchGreen
import com.example.ui.theme.LyricSwitchOff
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextStyles
import kotlin.math.min

@Composable
fun FloatingCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = LyricSurface,
    iconTint: Color = LyricTextPrimary,
    elevation: Dp = 4.dp,
    visualSize: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    testTag: String = ""
) {
    val touchSize = if (visualSize > 48.dp) visualSize else 48.dp
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(touchSize)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            shadowElevation = elevation,
            modifier = Modifier.size(visualSize)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = iconTint,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

@Composable
fun PillPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = LyricAccent,
    contentColor: Color = Color.White,
    testTag: String = ""
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = LyricDisabledButton,
            disabledContentColor = Color.White
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        modifier = modifier
            .height(52.dp)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
    ) {
        Text(
            text = text,
            style = LyricTextStyles.uiSemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun LyricToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    checkedColor: Color = LyricSwitchGreen,
    testTag: String = ""
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "switch_thumb"
    )
    val trackAlpha by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "switch_track"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) }
            )
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(50))
                .background(LyricSwitchOff)
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(checkedColor.copy(alpha = trackAlpha))
            )
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset, y = 2.dp)
                    .size(28.dp)
                    .shadow(2.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
fun LyricPreviewStage(
    lyrics: List<LyricLine>,
    currentPositionMs: Long,
    displayMode: LyricDisplayMode,
    videoStyle: VideoStyle,
    modifier: Modifier = Modifier,
    title: String = "",
    artist: String = "",
    trimStartMs: Long = 0L
) {
    val context = LocalContext.current
    val paints = remember(context, videoStyle) { LyricVideoRenderer.Paints(context, videoStyle) }
    val spec = remember(title, artist, lyrics, displayMode, trimStartMs, videoStyle) {
        VideoRenderSpec(
            title = title,
            artist = artist,
            lyrics = lyrics,
            displayMode = displayMode,
            trimStartMs = trimStartMs,
            videoStyle = videoStyle
        )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(Color.Black)
            .clipToBounds()
    ) {
        if (lyrics.isEmpty()) {
            Text(
                text = "Your lyrics will appear here",
                style = LyricTextStyles.previewSecondaryLine,
                color = Color.White.copy(alpha = 0.45f)
            )
        } else {
            Canvas(modifier = Modifier.matchParentSize()) {
                val cw = LyricVideoRenderer.CANVAS_WIDTH.toFloat()
                val ch = LyricVideoRenderer.CANVAS_HEIGHT.toFloat()
                val isPortraitBox = (size.height / size.width.coerceAtLeast(1f)) >= 1.35f

                drawIntoCanvas { composeCanvas ->
                    val native = composeCanvas.nativeCanvas
                    native.save()
                    if (isPortraitBox) {
                        // Exact 1:1 framing matching the 1080x1920 exported video
                        val scale = min(size.width / cw, size.height / ch)
                        val offsetX = (size.width - cw * scale) / 2f
                        val offsetY = (size.height - ch * scale) / 2f
                        native.translate(offsetX, offsetY)
                        native.scale(scale, scale)
                    } else {
                        // Compact editor preview: same widths/wrapping/glide, centered on ANCHOR_Y
                        val scale = size.width / cw
                        val offsetY = (size.height * 0.46f) - (LyricVideoRenderer.ANCHOR_Y * scale)
                        native.translate(0f, offsetY)
                        native.scale(scale, scale)
                    }
                    LyricVideoRenderer.drawFrame(
                        canvas = native,
                        spec = spec,
                        songTimeMs = currentPositionMs,
                        paints = paints
                    )
                    native.restore()
                }
            }
        }
    }
}
