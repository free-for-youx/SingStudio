package com.singstudio.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.singstudio.app.core.theme.StudioAmber
import com.singstudio.app.core.theme.StudioRecordRed
import com.singstudio.app.core.theme.StudioSafeGreen
import com.singstudio.app.core.theme.StudioSecondary
import com.singstudio.app.domain.model.AudioRouteStatus
import com.singstudio.app.domain.model.FeedbackAlertState
import com.singstudio.app.domain.model.FeedbackSeverity

@Composable
fun WaveformVisualizer(
    amplitudes: List<Float>,
    isRecording: Boolean,
    isFeedbackAlert: Boolean,
    modifier: Modifier = Modifier
) {
    val activeColor by animateColorAsState(
        targetValue = when {
            isFeedbackAlert -> StudioRecordRed
            isRecording -> StudioSecondary
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        },
        label = "waveformColor"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(78.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .border(
                width = 1.dp,
                color = if (isFeedbackAlert) StudioRecordRed.copy(alpha = 0.7f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(54.dp)) {
            val count = amplitudes.size.coerceAtLeast(1)
            val gap = 4.dp.toPx()
            val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
            val centerY = size.height / 2f

            amplitudes.forEachIndexed { index, raw ->
                val clamped = raw.coerceIn(0.05f, 1.0f)
                val barHeight = (size.height * clamped).coerceAtLeast(4.dp.toPx())
                val x = index * (barWidth + gap)
                drawRoundRect(
                    color = activeColor.copy(alpha = if (isRecording) 0.55f + 0.45f * clamped else 0.4f),
                    topLeft = Offset(x, centerY - barHeight / 2f),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }
    }
}

@Composable
fun AudioRouteBadge(
    status: AudioRouteStatus,
    modifier: Modifier = Modifier
) {
    val icon = when {
        status.isBluetoothOutputConnected -> Icons.Rounded.BluetoothAudio
        status.outputTypeLabel.contains("Wired", ignoreCase = true) -> Icons.Rounded.Headphones
        else -> Icons.Rounded.Speaker
    }
    val tint = if (status.isBluetoothOutputConnected) StudioSafeGreen else MaterialTheme.colorScheme.secondary

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = tint.copy(alpha = 0.14f),
        border = androidx.compose.foundation.BorderStroke(1.dp, tint.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
            Icon(
                imageVector = icon,
                contentDescription = status.outputTypeLabel,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "${status.outputDeviceName} • Mic: Built-in",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
fun FeedbackAlertBanner(
    alert: FeedbackAlertState,
    modifier: Modifier = Modifier
) {
    if (!alert.isFeedbackDetected || alert.severity == FeedbackSeverity.NONE) return

    val accentColor: Color = if (alert.severity == FeedbackSeverity.CRITICAL) {
        StudioRecordRed
    } else {
        StudioAmber
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = accentColor.copy(alpha = 0.16f),
        border = androidx.compose.foundation.BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = "Feedback warning",
                tint = accentColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (alert.isAutoMuted) "Feedback Protection: Mic Soft-Muted" else "Feedback Warning",
                    style = MaterialTheme.typography.titleMedium,
                    color = accentColor
                )
                Text(
                    text = alert.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
