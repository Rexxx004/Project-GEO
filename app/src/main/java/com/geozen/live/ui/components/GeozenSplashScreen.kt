package com.geozen.live.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geozen.live.R
import com.geozen.live.ui.theme.GeozenDisplayFont
import com.geozen.live.ui.theme.GeozenMonoFont
import kotlinx.coroutines.delay

/**
 * Restrained, handcrafted startup screen for GEOZEN.
 *
 * Intentionally avoids sci-fi rings, floating particles, and heavy glows.
 * Focuses on a calm matte canvas, the original GEOZEN mark, a subtle single
 * brushed-amber sheen, and poised typography — respecting reduced motion.
 */
@Composable
fun GeozenPremiumSplashScreen(
    darkTheme: Boolean,
    accentColor: Color,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) <= 0.01f
        }.getOrDefault(false)
    }

    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            delay(280L)
            onFinished()
        } else {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1280, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            )
            delay(160L)
            onFinished()
        }
    }

    val t = progress.value

    fun phase(start: Float, end: Float): Float {
        val raw = ((t - start) / (end - start)).coerceIn(0f, 1f)
        return FastOutSlowInEasing.transform(raw)
    }

    val markAlpha = phase(0.00f, 0.44f)
    val markScale = 0.94f + 0.06f * phase(0.00f, 0.56f)
    val sheenPos = ((t - 0.30f) / 0.52f).coerceIn(-0.4f, 1.4f)
    val titleAlpha = phase(0.28f, 0.72f)
    val titleRise = 1f - titleAlpha
    val ruleWidthFraction = phase(0.42f, 0.80f)
    val captionAlpha = phase(0.50f, 0.88f)

    // Quiet, natural warm amber harmonized with the user's accent choice
    val warmAmber = lerp(Color(0xFFD9AE5F), accentColor, 0.28f)
    val bgColor = if (darkTheme) Color(0xFF0B0E13) else Color(0xFFF4F5F7)
    val tileTop = if (darkTheme) Color(0xFF171A20) else Color(0xFF1C1F26)
    val tileBottom = if (darkTheme) Color(0xFF101318) else Color(0xFF12151B)
    val wordmarkColor = if (darkTheme) Color(0xFFF2F3F5) else Color(0xFF151922)
    val captionColor = if (darkTheme) Color(0xFF8C93A0) else Color(0xFF5D6574)
    val rimColor = warmAmber.copy(alpha = if (darkTheme) 0.22f else 0.28f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .graphicsLayer { translationY = (-12).dp.toPx() }
        ) {
            // Original GEOZEN emblem inside a clean matte chamfered tile
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .graphicsLayer {
                        alpha = markAlpha
                        scaleX = markScale
                        scaleY = markScale
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.verticalGradient(listOf(tileTop, tileBottom)))
                    .border(0.9.dp, rimColor, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.geozen_icon_foreground),
                    contentDescription = "GEOZEN",
                    modifier = Modifier.size(76.dp)
                )

                // Single restrained brushed-amber light pass
                if (!reducedMotion && sheenPos in -0.25f..1.25f) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val center = (w + h) * sheenPos
                        val half = w * 0.26f
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    warmAmber.copy(alpha = 0.14f),
                                    Color.White.copy(alpha = 0.08f),
                                    Color.Transparent
                                ),
                                start = Offset(center - half, 0f),
                                end = Offset(center + half, h)
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // Wordmark
            Text(
                text = "GEOZEN",
                fontFamily = GeozenDisplayFont,
                color = wordmarkColor,
                fontSize = 27.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 4.2.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = titleAlpha
                    translationY = 6.dp.toPx() * titleRise
                }
            )

            Spacer(Modifier.height(10.dp))

            // Single minimal amber hairline rule
            Box(
                modifier = Modifier
                    .width((24f * ruleWidthFraction).dp)
                    .height(1.5.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(warmAmber.copy(alpha = 0.72f))
            )

            Spacer(Modifier.height(10.dp))

            // Quiet studio subtitle
            Text(
                text = "LIVE STUDIO",
                fontFamily = GeozenMonoFont,
                color = captionColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 2.4.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = captionAlpha
                    translationY = 4.dp.toPx() * (1f - captionAlpha)
                }
            )
        }
    }
}
