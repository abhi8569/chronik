package app.chronik.chronik_app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chronik.chronik_app.R
import app.chronik.chronik_app.ui.theme.Newsreader
import app.chronik.chronik_app.ui.theme.Tangerine
import kotlin.math.max

@Composable
fun Wordmark(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onBackground) {
    Text(
        text = "Chronik",
        modifier = modifier,
        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = Newsreader),
        color = color,
        maxLines = 1
    )
}

@Composable
fun ChronikLogo(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onBackground
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.ic_splash_logo),
            contentDescription = null,
            modifier = Modifier.size(44.dp)
        )
        Text(
            text = "Chronik",
            style = MaterialTheme.typography.headlineLarge.copy(fontFamily = Newsreader),
            color = color,
            maxLines = 1
        )
    }
}

@Composable
fun ChronikMark(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.ic_splash_logo),
        contentDescription = "Chronik",
        modifier = modifier
    )
}

@Composable
fun WaveformMark(
    modifier: Modifier = Modifier,
    barsColor: Color = MaterialTheme.colorScheme.primary,
    accent: Color = Tangerine
) {
    Canvas(modifier = modifier) {
        val widths = listOf(0.34f, 0.58f, 0.9f, 0.62f, 0.78f, 0.46f, 0.3f)
        val gap = size.width * 0.028f
        val barWidth = (size.width - gap * (widths.size - 1)) / widths.size
        val centerY = size.height * 0.55f
        widths.forEachIndexed { index, factor ->
            val height = max(size.height * 0.12f, size.height * 0.72f * factor)
            val left = index * (barWidth + gap)
            drawRoundRect(
                color = barsColor,
                topLeft = Offset(left, centerY - height / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
        drawCircle(
            color = accent,
            radius = size.width * 0.055f,
            center = Offset(size.width * 0.86f, size.height * 0.18f)
        )
    }
}

@Composable
fun LiveWaveform(
    amplitudes: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    accent: Color = Tangerine
) {
    Canvas(modifier = modifier) {
        val count = 40
        val data = if (amplitudes.isEmpty()) List(count) { 0.08f } else {
            List(count) { index ->
                val sourceIndex = (index * amplitudes.size / count).coerceIn(0, amplitudes.size - 1)
                amplitudes[sourceIndex].coerceIn(0.04f, 1f)
            }
        }
        val gap = size.width * 0.006f
        val barWidth = (size.width - gap * (count - 1)) / count
        val centerY = size.height / 2f
        data.forEachIndexed { index, value ->
            val height = max(size.height * 0.06f, size.height * 0.92f * value)
            val left = index * (barWidth + gap)
            drawRoundRect(
                color = if (index % 9 == 4) accent else color,
                topLeft = Offset(left, centerY - height / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun ChronikCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable () -> Unit
) {
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = MaterialTheme.shapes.large,
            color = color,
            tonalElevation = 0.dp,
            content = content
        )
    } else {
        Surface(
            modifier = modifier,
            shape = MaterialTheme.shapes.large,
            color = color,
            tonalElevation = 0.dp,
            content = content
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = MaterialTheme.typography.labelSmall.letterSpacing
    )
}

@Composable
fun StatusPill(
    text: String,
    icon: ImageVector? = null,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = container
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp), tint = content)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                maxLines = 1
            )
        }
    }
}

@Composable
fun CloudPill(backedUp: Boolean, hasRemote: Boolean = false, modifier: Modifier = Modifier) {
    StatusPill(
        text = when {
            backedUp -> "Backed up"
            hasRemote -> "Needs backup"
            else -> "On device"
        },
        icon = if (backedUp) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
        container = if (backedUp) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        content = if (backedUp) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier
    )
}

@Composable
fun ProviderBadge(name: String, modifier: Modifier = Modifier) {
    val letter = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = letter,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = Newsreader),
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(32.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(0.92f)
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            androidx.compose.material3.Button(onClick = onAction) {
                Text(actionLabel)
            }
        }
        if (secondaryLabel != null && onSecondary != null) {
            androidx.compose.material3.TextButton(onClick = onSecondary) {
                Text(secondaryLabel)
            }
        }
    }
}

@Composable
fun ErrorBanner(message: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer
        )
    }
}

@Composable
fun ThinProgress(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.tertiary) {
    androidx.compose.material3.LinearProgressIndicator(
        modifier = modifier.fillMaxWidth().height(2.dp),
        color = color,
        trackColor = Color.Transparent,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp
    )
}

@Composable
fun RecordingSignal(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawCircle(color = Tangerine.copy(alpha = 0.18f), radius = size.minDimension / 2f)
        drawCircle(color = Tangerine, radius = size.minDimension / 4.2f)
        drawCircle(
            color = Tangerine.copy(alpha = 0.9f),
            radius = size.minDimension / 2.8f,
            style = Stroke(width = 1.5.dp.toPx())
        )
    }
}
