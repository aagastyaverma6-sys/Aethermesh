package com.example.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.mesh.MeshNode
import com.example.mesh.MeshRouter
import com.example.mesh.NodeRole
import com.example.mesh.PinCategory
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.CardSurface
import com.example.ui.theme.HairlineBorderStrong
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed
import com.example.viewmodel.MeshCommandUiState
import kotlin.math.hypot
import kotlin.math.min

@Composable
fun RadarCanvas(
    state: MeshCommandUiState,
    onDragNode: (String, Float, Float) -> Unit,
    onTapNode: (String?) -> Unit,
    onDropPinAt: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val radarDesc = stringResource(R.string.cd_radar_canvas)

    val latestNodes by rememberUpdatedState(state.nodes)
    val latestArmedPin by rememberUpdatedState(state.armedPinCategory)

    val infiniteTransition = rememberInfiniteTransition(label = "radar_link")
    val linkPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 32f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "link_phase"
    )

    Canvas(
        modifier = modifier
            .semantics { contentDescription = radarDesc }
            .testTag("mesh_radar_canvas")
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val halfW = size.width / 2f
                    val halfH = size.height / 2f
                    val radiusPx = min(halfW, halfH) * 0.88f
                    if (radiusPx <= 0f) return@detectTapGestures

                    val tapXKm = ((offset.x - halfW) / radiusPx) * MeshRouter.RADAR_RADIUS_KM
                    val tapYKm = ((offset.y - halfH) / radiusPx) * MeshRouter.RADAR_RADIUS_KM

                    if (latestArmedPin != null) {
                        onDropPinAt(tapXKm, tapYKm)
                        return@detectTapGestures
                    }

                    val hitThreshold = 28.dp.toPx()
                    var hitNode: MeshNode? = null
                    var minDist = Float.MAX_VALUE
                    for (node in latestNodes) {
                        val nx = halfW + (node.xKm / MeshRouter.RADAR_RADIUS_KM) * radiusPx
                        val ny = halfH + (node.yKm / MeshRouter.RADAR_RADIUS_KM) * radiusPx
                        val d = hypot(offset.x - nx, offset.y - ny)
                        if (d <= hitThreshold && d < minDist) {
                            minDist = d
                            hitNode = node
                        }
                    }
                    onTapNode(hitNode?.id)
                }
            }
            .pointerInput(Unit) {
                var draggedId: String? = null
                detectDragGestures(
                    onDragStart = { startOffset ->
                        val halfW = size.width / 2f
                        val halfH = size.height / 2f
                        val radiusPx = min(halfW, halfH) * 0.88f
                        if (radiusPx <= 0f) return@detectDragGestures

                        val hitThreshold = 32.dp.toPx()
                        var bestId: String? = null
                        var minDist = Float.MAX_VALUE
                        for (node in latestNodes) {
                            if (node.role == NodeRole.SELF) continue
                            val nx = halfW + (node.xKm / MeshRouter.RADAR_RADIUS_KM) * radiusPx
                            val ny = halfH + (node.yKm / MeshRouter.RADAR_RADIUS_KM) * radiusPx
                            val d = hypot(startOffset.x - nx, startOffset.y - ny)
                            if (d <= hitThreshold && d < minDist) {
                                minDist = d
                                bestId = node.id
                            }
                        }
                        draggedId = bestId
                        if (bestId != null) onTapNode(bestId)
                    },
                    onDragEnd = { draggedId = null },
                    onDragCancel = { draggedId = null },
                    onDrag = { change, _ ->
                        val id = draggedId ?: return@detectDragGestures
                        change.consume()
                        val halfW = size.width / 2f
                        val halfH = size.height / 2f
                        val radiusPx = min(halfW, halfH) * 0.88f
                        if (radiusPx <= 0f) return@detectDragGestures
                        val newXKm = ((change.position.x - halfW) / radiusPx) * MeshRouter.RADAR_RADIUS_KM
                        val newYKm = ((change.position.y - halfH) / radiusPx) * MeshRouter.RADAR_RADIUS_KM
                        onDragNode(id, newXKm, newYKm)
                    }
                )
            }
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxRadius = min(size.width, size.height) * 0.44f
        val nodeMap = state.nodes.associateBy { it.id }

        fun toScreen(xKm: Float, yKm: Float): Offset = Offset(
            x = center.x + (xKm / MeshRouter.RADAR_RADIUS_KM) * maxRadius,
            y = center.y + (yKm / MeshRouter.RADAR_RADIUS_KM) * maxRadius
        )

        // Concentric distance rings
        for (km in 1..5) {
            val r = maxRadius * (km / 5f)
            drawCircle(
                color = HairlineBorderStrong.copy(alpha = if (km == 5) 0.9f else 0.5f),
                radius = r,
                center = center,
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = if (km < 5) PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) else null
                )
            )
            val labelRes = textMeasurer.measure(
                text = "${km}km",
                style = TextStyle(fontFamily = MonoFontFamily, fontSize = 8.sp, color = InkMuted)
            )
            drawText(labelRes, topLeft = Offset(center.x + 3.dp.toPx(), center.y - r + 2.dp.toPx()))
        }

        drawLine(
            color = HairlineBorderStrong.copy(alpha = 0.45f),
            start = Offset(center.x - maxRadius, center.y),
            end = Offset(center.x + maxRadius, center.y),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = HairlineBorderStrong.copy(alpha = 0.45f),
            start = Offset(center.x, center.y - maxRadius),
            end = Offset(center.x, center.y + maxRadius),
            strokeWidth = 1.dp.toPx()
        )

        // Active range horizon ring
        val effectiveRange = if (state.longRangeBleEnabled) {
            (state.linkRangeKm * 1.45f).coerceAtMost(MeshRouter.RADAR_RADIUS_KM)
        } else {
            state.linkRangeKm
        }
        val horizonR = maxRadius * (effectiveRange / MeshRouter.RADAR_RADIUS_KM)
        drawCircle(
            color = AccentTeal.copy(alpha = 0.28f),
            radius = horizonR,
            center = center,
            style = Stroke(
                width = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
            )
        )

        val dashEffect = if (state.batterySaverEnabled) null else PathEffect.dashPathEffect(floatArrayOf(10f, 6f), -linkPhase)

        for (link in state.links) {
            val a = nodeMap[link.fromId] ?: continue
            val b = nodeMap[link.toId] ?: continue
            val p1 = toScreen(a.xKm, a.yKm)
            val p2 = toScreen(b.xKm, b.yKm)
            when {
                link.isRerouteHighlight -> drawLine(
                    color = StatusAmber,
                    start = p1,
                    end = p2,
                    strokeWidth = 2.2.dp.toPx(),
                    pathEffect = dashEffect
                )
                link.isActiveRoute -> drawLine(
                    color = AccentTeal,
                    start = p1,
                    end = p2,
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = dashEffect
                )
                else -> drawLine(
                    color = AccentTeal.copy(alpha = 0.30f),
                    start = p1,
                    end = p2,
                    strokeWidth = 1.dp.toPx()
                )
            }
        }

        for (pin in state.pins) {
            val pos = toScreen(pin.xKm, pin.yKm)
            val color = pinColor(pin.category)
            drawCircle(color = color.copy(alpha = 0.2f), radius = 10.dp.toPx(), center = pos)
            drawCircle(color = color, radius = 4.5.dp.toPx(), center = pos)
            val pinLabel = textMeasurer.measure(
                text = pin.category.shortCode,
                style = TextStyle(fontFamily = MonoFontFamily, fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = color)
            )
            drawText(pinLabel, topLeft = Offset(pos.x + 7.dp.toPx(), pos.y - 6.dp.toPx()))
        }

        for (node in state.nodes) {
            val pos = toScreen(node.xKm, node.yKm)
            val isSelected = node.id == state.selectedNodeId
            val nodeColor = when {
                !node.isOnline -> StatusRed
                node.role == NodeRole.SELF -> AccentTeal
                node.isCodedPhy -> StatusGreen
                else -> InkPrimary
            }

            if (isSelected) {
                drawCircle(
                    color = InkPrimary,
                    radius = 13.dp.toPx(),
                    center = pos,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            if (!node.isOnline) {
                val x = 5.dp.toPx()
                drawLine(StatusRed, Offset(pos.x - x, pos.y - x), Offset(pos.x + x, pos.y + x), strokeWidth = 2.dp.toPx())
                drawLine(StatusRed, Offset(pos.x + x, pos.y - x), Offset(pos.x - x, pos.y + x), strokeWidth = 2.dp.toPx())
            } else {
                drawCircle(color = CardSurface, radius = 7.dp.toPx(), center = pos)
                drawCircle(color = nodeColor, radius = 5.dp.toPx(), center = pos)
            }

            val labelText = if (node.role == NodeRole.SELF) {
                "You (${state.selfCallsign.take(10)})"
            } else {
                node.label.take(14)
            }
            val measured = textMeasurer.measure(
                text = labelText,
                style = TextStyle(
                    fontFamily = MonoFontFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (node.isOnline) InkPrimary else StatusRed
                )
            )
            drawText(measured, topLeft = Offset(pos.x - measured.size.width / 2f, pos.y + 9.dp.toPx()))
        }

        val pulse = state.packetPulse
        if (pulse.isActive && pulse.currentSegmentIndex < pulse.path.lastIndex) {
            val fromNode = nodeMap[pulse.path[pulse.currentSegmentIndex]]
            val toNode = nodeMap[pulse.path[pulse.currentSegmentIndex + 1]]
            if (fromNode != null && toNode != null) {
                val p1 = toScreen(fromNode.xKm, fromNode.yKm)
                val p2 = toScreen(toNode.xKm, toNode.yKm)
                val pulsePos = Offset(
                    x = p1.x + (p2.x - p1.x) * pulse.segmentProgress,
                    y = p1.y + (p2.y - p1.y) * pulse.segmentProgress
                )
                val pulseColor = if (pulse.isRerouted) StatusAmber else AccentTeal
                drawCircle(color = pulseColor.copy(alpha = 0.25f), radius = 11.dp.toPx(), center = pulsePos)
                drawCircle(color = pulseColor, radius = 4.5.dp.toPx(), center = pulsePos)
            }
        }
    }
}

fun pinColor(category: PinCategory): Color = when (category) {
    PinCategory.BLOCKED_ROAD -> StatusRed
    PinCategory.MEDICAL_AID -> StatusAmber
    PinCategory.SAFE_SHELTER -> StatusGreen
    PinCategory.CLEAN_WATER -> AccentTeal
}

fun pinIcon(category: PinCategory) = when (category) {
    PinCategory.BLOCKED_ROAD -> Icons.Default.ReportProblem
    PinCategory.MEDICAL_AID -> Icons.Default.LocalHospital
    PinCategory.SAFE_SHELTER -> Icons.Default.Home
    PinCategory.CLEAN_WATER -> Icons.Default.WaterDrop
}
