package com.g2ray.control.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.g2ray.control.ui.theme.ChampagneBottom
import com.g2ray.control.ui.theme.ChampagneMid
import com.g2ray.control.ui.theme.ChampagneTop
import com.g2ray.control.ui.theme.ConnectingBottom
import com.g2ray.control.ui.theme.ConnectingMid
import com.g2ray.control.ui.theme.ConnectingTop
import com.g2ray.control.ui.theme.CosmicBottom
import com.g2ray.control.ui.theme.CosmicMid
import com.g2ray.control.ui.theme.CosmicTop
import com.g2ray.control.ui.theme.GoldText
import com.g2ray.control.ui.theme.OrbConnectingDark
import com.g2ray.control.ui.theme.OrbConnectingLight
import com.g2ray.control.ui.theme.OrbConnectingMid
import com.g2ray.control.ui.theme.OrbGoldDark
import com.g2ray.control.ui.theme.OrbGoldHighlight
import com.g2ray.control.ui.theme.OrbGoldLight
import com.g2ray.control.ui.theme.OrbGoldMid
import com.g2ray.control.ui.theme.OrbIndigoDark
import com.g2ray.control.ui.theme.OrbIndigoHighlight
import com.g2ray.control.ui.theme.OrbIndigoLight
import com.g2ray.control.ui.theme.OrbIndigoMid
import com.g2ray.control.ui.theme.PeriwinkleText
import com.g2ray.control.vpn.VpnStatus

private data class StarDot(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val alpha: Float,
    val group: Int
)

@Composable
fun StarfieldBackground(
    status: VpnStatus,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isConnected = status == VpnStatus.CONNECTED
    val isConnecting = status == VpnStatus.STARTING_CODESPACE ||
        status == VpnStatus.CONNECTING ||
        status == VpnStatus.STOPPING

    val topColor by animateColorAsState(
        targetValue = when {
            isConnected -> ChampagneTop
            isConnecting -> ConnectingTop
            else -> CosmicTop
        },
        animationSpec = tween(750),
        label = "bgTop"
    )
    val midColor by animateColorAsState(
        targetValue = when {
            isConnected -> ChampagneMid
            isConnecting -> ConnectingMid
            else -> CosmicMid
        },
        animationSpec = tween(750),
        label = "bgMid"
    )
    val bottomColor by animateColorAsState(
        targetValue = when {
            isConnected -> ChampagneBottom
            isConnecting -> ConnectingBottom
            else -> CosmicBottom
        },
        animationSpec = tween(750),
        label = "bgBottom"
    )

    val starTransition = rememberInfiniteTransition(label = "starTwinkle")
    val twinkleA by starTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "twinkleA"
    )
    val twinkleB by starTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(3100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "twinkleB"
    )

    val stars = remember {
        listOf(
            StarDot(0.08f, 0.14f, 1.1f, 0.45f, 0),
            StarDot(0.18f, 0.28f, 0.9f, 0.30f, 1),
            StarDot(0.24f, 0.11f, 1.4f, 0.55f, 0),
            StarDot(0.36f, 0.21f, 0.8f, 0.25f, 1),
            StarDot(0.45f, 0.08f, 1.0f, 0.35f, 0),
            StarDot(0.62f, 0.13f, 1.2f, 0.40f, 1),
            StarDot(0.75f, 0.09f, 0.9f, 0.30f, 0),
            StarDot(0.86f, 0.22f, 1.5f, 0.55f, 1),
            StarDot(0.92f, 0.34f, 1.0f, 0.30f, 0),
            StarDot(0.14f, 0.44f, 1.3f, 0.45f, 1),
            StarDot(0.28f, 0.52f, 0.8f, 0.25f, 0),
            StarDot(0.79f, 0.48f, 1.2f, 0.40f, 1),
            StarDot(0.89f, 0.59f, 1.0f, 0.35f, 0),
            StarDot(0.11f, 0.64f, 1.1f, 0.40f, 1),
            StarDot(0.54f, 0.72f, 1.3f, 0.45f, 0),
            StarDot(0.38f, 0.62f, 0.9f, 0.25f, 1),
            StarDot(0.72f, 0.67f, 0.9f, 0.30f, 0),
            StarDot(0.06f, 0.82f, 1.0f, 0.28f, 1),
            StarDot(0.94f, 0.78f, 1.1f, 0.30f, 0)
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(topColor, midColor, bottomColor)))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            stars.forEach { star ->
                val tw = if (star.group == 0) twinkleA else twinkleB
                val base = if (isConnected) star.alpha * 0.6f else star.alpha
                drawCircle(
                    color = Color.White.copy(alpha = base * tw),
                    radius = star.radiusDp.dp.toPx(),
                    center = Offset(size.width * star.xFrac, size.height * star.yFrac)
                )
            }
        }
        content()
    }
}

@Composable
fun FourPointStarLogo(
    size: Dp = 28.dp,
    tint: Color = PeriwinkleText
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val path = Path().apply {
            moveTo(cx, h * 0.04f)
            quadraticTo(cx, cy * 0.78f, w * 0.96f, cy)
            quadraticTo(cx * 1.18f, cy, cx, h * 0.96f)
            quadraticTo(cx * 0.82f, cy, w * 0.04f, cy)
            quadraticTo(cx, cy * 0.78f, cx, h * 0.04f)
            close()
        }
        drawPath(path = path, color = tint)
    }
}

@Composable
fun CelestialPowerOrb(
    status: VpnStatus,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val isConnected = status == VpnStatus.CONNECTED
    val isConnecting = status == VpnStatus.STARTING_CODESPACE ||
        status == VpnStatus.CONNECTING ||
        status == VpnStatus.STOPPING

    val lightShade by animateColorAsState(
        targetValue = when {
            isConnected -> OrbGoldLight
            isConnecting -> OrbConnectingLight
            else -> OrbIndigoLight
        },
        animationSpec = tween(550),
        label = "orbLight"
    )
    val midShade by animateColorAsState(
        targetValue = when {
            isConnected -> OrbGoldMid
            isConnecting -> OrbConnectingMid
            else -> OrbIndigoMid
        },
        animationSpec = tween(550),
        label = "orbMid"
    )
    val darkShade by animateColorAsState(
        targetValue = when {
            isConnected -> OrbGoldDark
            isConnecting -> OrbConnectingDark
            else -> OrbIndigoDark
        },
        animationSpec = tween(550),
        label = "orbDark"
    )
    val highlightTint by animateColorAsState(
        targetValue = if (isConnected) OrbGoldHighlight else OrbIndigoHighlight,
        animationSpec = tween(550),
        label = "orbHighlight"
    )

    // One-shot golden shockwave on CONNECTED
    val shockwaveProgress = remember { Animatable(1f) }
    LaunchedEffect(isConnected) {
        if (isConnected) {
            shockwaveProgress.snapTo(0f)
            shockwaveProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing)
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "orbAnimations")
    val bloomScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 950 else 2500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bloomScale"
    )
    val orbitAngle1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit1"
    )
    val orbitAngle2 by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit2"
    )
    val ripple1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ripple1"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pressScale"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(228.dp)
            .scale(pressScale)
    ) {
        // Outer glow, sonar ripples, counter-rotating orbital arcs, and connected shockwave
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val orbRadius = 88.dp.toPx()

            // Ambient radial bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        lightShade.copy(alpha = if (isConnected) 0.36f else 0.24f),
                        midShade.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = orbRadius * 1.42f * bloomScale
                ),
                radius = orbRadius * 1.42f * bloomScale,
                center = center
            )

            // Expanding golden shockwave when transitioning to Connected
            if (isConnected && shockwaveProgress.value < 1f) {
                val p = shockwaveProgress.value
                drawCircle(
                    color = GoldText.copy(alpha = (1f - p) * 0.7f),
                    radius = orbRadius * (1.0f + p * 0.42f),
                    center = center,
                    style = Stroke(width = (3.5f * (1f - p) + 0.8f).dp.toPx())
                )
            }

            if (isConnecting) {
                // Sonar expanding ripple rings (2 staggered waves)
                val r1 = ripple1
                val r2 = (ripple1 + 0.5f) % 1f
                listOf(r1, r2).forEach { r ->
                    drawCircle(
                        color = PeriwinkleText.copy(alpha = (1f - r) * 0.55f),
                        radius = orbRadius * (1.02f + r * 0.32f),
                        center = center,
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                }

                // Orbital luminous sweep-gradient arc 1 (clockwise)
                rotate(degrees = orbitAngle1, pivot = center) {
                    val ringRadius = orbRadius * 1.12f
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.45f to Color.Transparent,
                            0.85f to PeriwinkleText.copy(alpha = 0.85f),
                            1.0f to Color.White
                        ),
                        startAngle = 0f,
                        sweepAngle = 210f,
                        useCenter = false,
                        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                        size = Size(ringRadius * 2f, ringRadius * 2f),
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // Orbital luminous sweep-gradient arc 2 (counter-clockwise)
                rotate(degrees = orbitAngle2, pivot = center) {
                    val ringRadius = orbRadius * 1.22f
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            0.9f to GoldText.copy(alpha = 0.55f),
                            1.0f to PeriwinkleText.copy(alpha = 0.9f)
                        ),
                        startAngle = 90f,
                        sweepAngle = 150f,
                        useCenter = false,
                        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                        size = Size(ringRadius * 2f, ringRadius * 2f),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }

        // Tactile clickable 3D sphere
        Box(
            modifier = Modifier
                .size(176.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension / 2f
                val lightSource = Offset(size.width * 0.34f, size.height * 0.26f)

                // Base 3D pearl sphere shading
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to highlightTint,
                            0.32f to lightShade,
                            0.72f to midShade,
                            1.0f to darkShade
                        ),
                        center = lightSource,
                        radius = radius * 1.45f
                    ),
                    radius = radius,
                    center = center
                )

                // Rotating brushed-metallic conic sheen while connecting
                if (isConnecting) {
                    rotate(degrees = orbitAngle1 * 0.65f, pivot = center) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                0.0f to Color.Transparent,
                                0.22f to Color.White.copy(alpha = 0.24f),
                                0.45f to Color.Transparent,
                                0.72f to PeriwinkleText.copy(alpha = 0.20f),
                                1.0f to Color.Transparent
                            ),
                            radius = radius,
                            center = center
                        )
                    }
                }

                // Subtle rim light
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.14f)),
                        center = Offset(size.width * 0.28f, size.height * 0.25f),
                        radius = radius * 1.1f
                    ),
                    radius = radius,
                    center = center
                )

                // Top-left glossy specular highlight
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.92f),
                            Color.White.copy(alpha = 0.28f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.36f, size.height * 0.22f),
                        radius = radius * 0.34f
                    ),
                    topLeft = Offset(size.width * 0.21f, size.height * 0.11f),
                    size = Size(size.width * 0.30f, size.height * 0.20f)
                )

                // Minimalist Power icon
                val iconColor = Color.White.copy(alpha = if (isConnecting) 0.55f else 0.92f)
                val strokeW = 2.5.dp.toPx()
                val iconRadius = radius * 0.28f
                drawArc(
                    color = iconColor,
                    startAngle = -52f,
                    sweepAngle = 284f,
                    useCenter = false,
                    topLeft = Offset(center.x - iconRadius, center.y - iconRadius),
                    size = Size(iconRadius * 2f, iconRadius * 2f),
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                drawLine(
                    color = iconColor,
                    start = Offset(center.x, center.y - iconRadius * 1.18f),
                    end = Offset(center.x, center.y - iconRadius * 0.05f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
