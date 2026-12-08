package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.utilities.TimeFormatters
import kotlin.math.ceil

data class ChartBarItem(
    val xLabel: String,
    val fullLabel: String,
    val valueMinutes: Float,
    val isHighlighted: Boolean = false
)

/**
 * Custom Canvas-based bar chart with dynamic Y-axis scaling, clean time-formatted axis labels,
 * optional goal threshold dashed guideline, and tap-to-inspect bar callout.
 */
@Composable
fun ZenithBarChart(
    items: List<ChartBarItem>,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 176.dp,
    goalLineMinutes: Float? = null,
    showEveryNthXLabel: Int = 1,
    emptyHint: String = "No recorded activity in this timeframe yet."
) {
    if (items.isEmpty()) {
        Text(
            text = emptyHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    var selectedIndex by remember(items) { mutableIntStateOf(-1) }

    val rawMax = maxOf(
        items.maxOfOrNull { it.valueMinutes } ?: 0f,
        goalLineMinutes ?: 0f
    )
    // Dynamic clean ceiling step (15m, 30m, 60m, 120m, 180m, etc.)
    val axisMaxMinutes = computeNiceAxisMax(rawMax)
    val midMinutes = axisMaxMinutes / 2f

    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val goalColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)

    Column(modifier = modifier.fillMaxWidth()) {
        // Interactive tooltip banner when a bar is tapped
        val selected = items.getOrNull(selectedIndex)
        if (selected != null) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selected.fullLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = TimeFormatters.formatDurationHuman((selected.valueMinutes * 60_000f).toLong()),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight),
            verticalAlignment = Alignment.Bottom
        ) {
            // Dynamic Y-Axis labels
            Column(
                modifier = Modifier
                    .height(chartHeight)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = formatAxisTick(axisMaxMinutes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatAxisTick(midMinutes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "0m",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(chartHeight)
                    .pointerInput(items) {
                        detectTapGestures { offset ->
                            if (items.isNotEmpty() && size.width > 0) {
                                val slotWidth = size.width.toFloat() / items.size.toFloat()
                                val idx = (offset.x / slotWidth).toInt().coerceIn(0, items.lastIndex)
                                selectedIndex = if (selectedIndex == idx) -1 else idx
                            }
                        }
                    }
            ) {
                val topPad = 6.dp.toPx()
                val bottomPad = 4.dp.toPx()
                val usableHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                // Horizontal grid lines (top, mid, baseline)
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                listOf(0f, 0.5f, 1f).forEach { fraction ->
                    val y = topPad + usableHeight * fraction
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = if (fraction < 1f) dashEffect else null
                    )
                }

                // Goal guideline if provided
                if (goalLineMinutes != null && goalLineMinutes > 0f && axisMaxMinutes > 0f) {
                    val goalFraction = (goalLineMinutes / axisMaxMinutes).coerceIn(0f, 1f)
                    val goalY = topPad + usableHeight * (1f - goalFraction)
                    drawLine(
                        color = goalColor,
                        start = Offset(0f, goalY),
                        end = Offset(size.width, goalY),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    )
                }

                val slotWidth = size.width / items.size.toFloat()
                val barWidth = (slotWidth * 0.58f).coerceIn(4.dp.toPx(), 26.dp.toPx())
                val corner = CornerRadius(barWidth / 2f, barWidth / 2f)

                items.forEachIndexed { index, item ->
                    val centerX = slotWidth * index + slotWidth / 2f
                    val left = centerX - barWidth / 2f

                    // Subtle background track capsule
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(left, topPad),
                        size = Size(barWidth, usableHeight),
                        cornerRadius = corner
                    )

                    if (item.valueMinutes > 0f && axisMaxMinutes > 0f) {
                        val heightFraction = (item.valueMinutes / axisMaxMinutes).coerceIn(0.03f, 1f)
                        val barHeight = usableHeight * heightFraction
                        val topY = topPad + usableHeight - barHeight
                        val isSelected = index == selectedIndex
                        val barBrush = Brush.verticalGradient(
                            colors = if (isSelected || item.isHighlighted) {
                                listOf(primaryColor, tertiaryColor)
                            } else {
                                listOf(primaryColor.copy(alpha = 0.88f), primaryColor.copy(alpha = 0.55f))
                            },
                            startY = topY,
                            endY = topPad + usableHeight
                        )
                        drawRoundRect(
                            brush = barBrush,
                            topLeft = Offset(left, topY),
                            size = Size(barWidth, barHeight),
                            cornerRadius = corner
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // X-Axis Labels aligned below Canvas
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 34.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            items.forEachIndexed { index, item ->
                val show = (index % showEveryNthXLabel == 0) || index == items.lastIndex
                if (show) {
                    Text(
                        text = item.xLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (index == selectedIndex) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

private fun computeNiceAxisMax(rawMaxMinutes: Float): Float {
    if (rawMaxMinutes <= 0f) return 60f
    return when {
        rawMaxMinutes <= 15f -> 15f
        rawMaxMinutes <= 30f -> 30f
        rawMaxMinutes <= 60f -> 60f
        rawMaxMinutes <= 120f -> 120f
        else -> (ceil(rawMaxMinutes / 60f) * 60f)
    }
}

private fun formatAxisTick(minutes: Float): String {
    val m = minutes.toInt()
    return when {
        m >= 60 && m % 60 == 0 -> "${m / 60}h"
        m >= 60 -> "${m / 60}h${m % 60}"
        else -> "${m}m"
    }
}
