package pro.irenica.glass.ui.mainscreen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pro.irenica.glass.R

@Composable
internal fun BatteryConnectionRow(level: Int?, charging: Boolean, rowHeight: Dp, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().height(rowHeight).clickable(onClick = onClick),
    verticalAlignment = Alignment.CenterVertically,
) {
    val normalizedLevel = (level ?: 0).coerceIn(0, 100)
    val batteryColor = when {
        normalizedLevel <= 15 -> Color(0xFFD93025)
        normalizedLevel < 50 -> Color(0xFFF9AB00)
        else -> Color(0xFF18A83B)
    }
    Icon(if (charging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd, null, Modifier.size(28.dp), batteryColor)
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(level?.let { stringResource(R.string.battery_level, it) } ?: stringResource(R.string.battery), fontWeight = FontWeight.SemiBold)
        LinearProgressIndicator(
            progress = { normalizedLevel / 100f },
            modifier = Modifier.fillMaxWidth().height(7.dp),
            color = batteryColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Butt,
        )
    }
}

@Composable
internal fun ConnectionStatusRow(
    icon: ImageVector,
    label: String? = null,
    connected: Boolean = true,
    rowHeight: Dp,
    onClick: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().height(rowHeight).clickable(onClick = onClick),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(28.dp), if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.width(18.dp))
    Icon(
        if (connected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
        if (connected) stringResource(R.string.status_connected_single) else null,
        Modifier.size(22.dp),
        if (connected) Color(0xFF18A83B) else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (!label.isNullOrBlank()) {
        Spacer(Modifier.width(10.dp))
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
    Spacer(Modifier.weight(1f))
}

@Composable
internal fun StatusPill(text: String, color: Color, icon: ImageVector) = Surface(
    color = color.copy(alpha = .12f), shape = RoundedCornerShape(50),
) {
    Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(12.dp), color)
        Spacer(Modifier.width(5.dp))
        Text(text, color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun GlassesMark(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) = Canvas(modifier) {
    val stroke = Stroke(width = size.minDimension * .09f)
    val lensWidth = size.width * .35f
    val lensHeight = size.height * .28f
    val top = size.height * .36f
    drawRoundRect(color, androidx.compose.ui.geometry.Offset(size.width * .08f, top), androidx.compose.ui.geometry.Size(lensWidth, lensHeight), androidx.compose.ui.geometry.CornerRadius(lensHeight * .42f), style = stroke)
    drawRoundRect(color, androidx.compose.ui.geometry.Offset(size.width * .57f, top), androidx.compose.ui.geometry.Size(lensWidth, lensHeight), androidx.compose.ui.geometry.CornerRadius(lensHeight * .42f), style = stroke)
    drawLine(color, androidx.compose.ui.geometry.Offset(size.width * .43f, size.height * .48f), androidx.compose.ui.geometry.Offset(size.width * .57f, size.height * .48f), stroke.width)
}
