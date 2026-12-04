package com.lumiere.vrcinema.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import kotlin.math.roundToInt

object LumiereColors {
    val GlassBg = Color(0xBD10131D)
    val GlassBgSubtle = Color(0x88141824)
    val RimTop = Color(0x52FFFFFF)
    val RimBottom = Color(0x14FFFFFF)
    val AccentBlue = Color(0xFF60A5FA)
    val AccentCyan = Color(0xFF93C5FD)
    val AccentAmber = Color(0xFFF59E0B)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val SurfaceChip = Color(0x22FFFFFF)
    val SurfaceChipActive = Color(0x4260A5FA)
}

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    backgroundColor: Color = LumiereColors.GlassBg,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(LumiereColors.RimTop, LumiereColors.RimBottom)),
                shape = shape
            ),
        content = content
    )
}

@Composable
fun SpringGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    accentColor: Color = LumiereColors.AccentBlue,
    shape: Shape = CircleShape,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "btnScale"
    )

    val bg = if (active) accentColor.copy(alpha = 0.28f) else LumiereColors.SurfaceChip
    val borderCol = if (active) accentColor.copy(alpha = 0.75f) else Color(0x2EFFFFFF)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bg)
            .border(1.dp, borderCol, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
fun GlassSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = LumiereColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = valueText,
                color = LumiereColors.AccentCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.height(30.dp),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = LumiereColors.AccentBlue,
                inactiveTrackColor = Color(0x33FFFFFF)
            )
        )
    }
}

/**
 * 1:1 direct-manipulation virtual thumbstick for free walking/strafing inside the 3D cinema.
 */
@Composable
fun VirtualMovementPad(
    onMoveVector: (x: Float, z: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var knobX by remember { mutableStateOf(0f) }
    var knobY by remember { mutableStateOf(0f) }
    val maxRadiusPx = 90f

    GlassPanel(
        modifier = modifier.size(124.dp),
        shape = CircleShape,
        backgroundColor = Color(0x880E111B)
    ) {
        Box(
            modifier = Modifier
                .size(124.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = {
                            knobX = 0f
                            knobY = 0f
                            onMoveVector(0f, 0f)
                        },
                        onDragCancel = {
                            knobX = 0f
                            knobY = 0f
                            onMoveVector(0f, 0f)
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        val nx = knobX + dragAmount.x
                        val ny = knobY + dragAmount.y
                        val dist = hypot(nx, ny)
                        if (dist > maxRadiusPx) {
                            knobX = nx * (maxRadiusPx / dist)
                            knobY = ny * (maxRadiusPx / dist)
                        } else {
                            knobX = nx
                            knobY = ny
                        }
                        // Up on screen (-Y) = walk forward (+Z in local fwd)
                        onMoveVector(knobX / maxRadiusPx, -knobY / maxRadiusPx)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .offset { IntOffset(knobX.roundToInt(), knobY.roundToInt()) }
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0xCCFFFFFF), Color(0x6693C5FD))
                        )
                    )
                    .border(1.dp, Color(0x88FFFFFF), CircleShape)
            )
        }
    }
}
