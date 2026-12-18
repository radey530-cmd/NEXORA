package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.security.QrCodeUtils
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraCyan
import com.example.ui.theme.NexoraDeepNavy
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary
import com.example.ui.theme.NexoraViolet

@Composable
fun NexoraOrbitalLogo(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        // Rounded badge background
        drawRoundRect(
            brush = Brush.linearGradient(listOf(Color(0xFF0A2E1F), NexoraDeepNavy)),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.24f, w * 0.24f)
        )

        // Orbital ring
        rotate(degrees = -28f, pivot = Offset(w * 0.5f, h * 0.5f)) {
            drawOval(
                brush = Brush.linearGradient(listOf(NexoraCyan, NexoraEmeraldNeon, NexoraViolet)),
                topLeft = Offset(w * 0.08f, h * 0.27f),
                size = Size(w * 0.84f, h * 0.46f),
                style = Stroke(width = w * 0.075f, cap = StrokeCap.Round)
            )
        }

        // Bold N glyph
        val nPath = Path().apply {
            moveTo(w * 0.28f, h * 0.72f)
            lineTo(w * 0.28f, h * 0.28f)
            lineTo(w * 0.42f, h * 0.28f)
            lineTo(w * 0.62f, h * 0.58f)
            lineTo(w * 0.62f, h * 0.28f)
            lineTo(w * 0.74f, h * 0.28f)
            lineTo(w * 0.74f, h * 0.72f)
            lineTo(w * 0.60f, h * 0.72f)
            lineTo(w * 0.40f, h * 0.42f)
            lineTo(w * 0.40f, h * 0.72f)
            close()
        }
        drawPath(nPath, color = Color.White)

        // Small chat bubble dot at bottom-right
        drawCircle(
            color = Color.White,
            radius = w * 0.11f,
            center = Offset(w * 0.78f, h * 0.77f)
        )
        drawCircle(
            color = NexoraEmeraldPrimary,
            radius = w * 0.035f,
            center = Offset(w * 0.78f, h * 0.77f)
        )
    }
}

@Composable
fun SoundMuteChip(
    isMuted: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (isMuted) Color(0x33FF3B30) else Color(0x3335E05A),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onToggle)
            .testTag("sound_mute_chip")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = stringResource(if (isMuted) R.string.sound_muted else R.string.sound_on),
                tint = if (isMuted) Color(0xFFFF8A80) else NexoraEmeraldNeon,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(if (isMuted) R.string.sound_muted else R.string.sound_on),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White
            )
        }
    }
}

@Composable
fun NexoraTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val ext = LocalNexoraColors.current
    Surface(
        color = ext.headerContainer,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("topbar_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(6.dp))
                NexoraOrbitalLogo(size = 34.dp)
                Spacer(modifier = Modifier.width(10.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB4E8C9),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            SoundMuteChip(isMuted = isSoundMuted, onToggle = onToggleSoundMute)
            actions()
        }
    }
}

@Composable
fun ContactAvatar(
    name: String,
    isOnline: Boolean = false,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    val ext = LocalNexoraColors.current
    val initial = name.trim().firstOrNull()?.uppercase() ?: "N"
    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(NexoraEmeraldPrimary, NexoraCyan))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
        if (isOnline) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(ext.onlineDot)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}

@Composable
fun NexoraQrCard(
    payload: String,
    size: Dp = 190.dp,
    modifier: Modifier = Modifier
) {
    val bitmap: Bitmap? = remember(payload) { QrCodeUtils.generateQrBitmap(payload, 512) }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        shadowElevation = 6.dp,
        modifier = modifier.padding(4.dp)
    ) {
        Box(
            modifier = Modifier.padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "QR Code",
                    modifier = Modifier.size(size)
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .padding(3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    NexoraOrbitalLogo(size = 34.dp)
                }
            } else {
                Text("QR unavailable", color = Color.Black)
            }
        }
    }
}
