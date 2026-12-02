package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SabTheme

/**
 * Draws a cached, GPU-cheap ambient radial backdrop behind Liquid Glass surfaces.
 * Uses zero real-time blur or offscreen render targets for 120Hz/144Hz smoothness.
 */
@Composable
fun LiquidGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val baseBg = MaterialTheme.colorScheme.background
    val sabColors = SabTheme.colors

    Box(
        modifier = modifier
            .background(baseBg)
            .drawWithCache {
                val topRightOrb = Brush.radialGradient(
                    colors = listOf(sabColors.ambientBlueOrb, Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.08f),
                    radius = size.maxDimension * 0.52f
                )
                val bottomLeftOrb = Brush.radialGradient(
                    colors = listOf(sabColors.ambientCyanOrb, Color.Transparent),
                    center = Offset(size.width * 0.14f, size.height * 0.72f),
                    radius = size.maxDimension * 0.46f
                )
                onDrawBehind {
                    drawRect(brush = topRightOrb)
                    drawRect(brush = bottomLeftOrb)
                }
            },
        content = content
    )
}

/**
 * Zero-lag Liquid Glass container crafted with translucent vertical gradient fill,
 * diagonal specular border highlight, and subtle inner top sheen.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    elevated: Boolean = false,
    accentBorderColor: Color? = null,
    containerTint: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val sabColors = SabTheme.colors
    val topColor = containerTint ?: if (elevated) sabColors.glassElevatedTop else sabColors.glassTop
    val bottomColor = containerTint?.copy(alpha = (containerTint.alpha * 0.82f).coerceIn(0f, 1f))
        ?: if (elevated) sabColors.glassElevatedBottom else sabColors.glassBottom

    val fillBrush = remember(topColor, bottomColor) {
        Brush.verticalGradient(colors = listOf(topColor, bottomColor))
    }

    val borderStart = accentBorderColor?.copy(alpha = 0.75f) ?: sabColors.glassBorderHighlight
    val borderEnd = accentBorderColor?.copy(alpha = 0.25f) ?: sabColors.glassBorderEdge
    val borderBrush = remember(borderStart, borderEnd) {
        Brush.linearGradient(colors = listOf(borderStart, borderEnd))
    }

    val sheenColor = sabColors.glassSheen

    val baseModifier = modifier
        .clip(shape)
        .background(brush = fillBrush, shape = shape)
        .border(width = 1.dp, brush = borderBrush, shape = shape)
        .drawWithCache {
            val inset = 1.dp.toPx()
            val topHighlight = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, sheenColor, Color.Transparent)
            )
            onDrawWithContent {
                drawContent()
                drawLine(
                    brush = topHighlight,
                    start = Offset(size.width * 0.12f, inset),
                    end = Offset(size.width * 0.88f, inset),
                    strokeWidth = inset
                )
            }
        }
        .let { mod ->
            if (onClick != null) {
                mod
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = onClick)
            } else {
                mod
            }
        }

    Column(
        modifier = baseModifier,
        content = content
    )
}

/**
 * Lightweight rounded glass surface modifier for custom Box/Row layouts (e.g. nav dock or headers).
 */
@Composable
fun Modifier.liquidGlassSurface(
    cornerRadius: Dp = 22.dp,
    elevated: Boolean = false,
    accentBorder: Color? = null
): Modifier {
    val sabColors = SabTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    val topColor = if (elevated) sabColors.glassElevatedTop else sabColors.glassTop
    val bottomColor = if (elevated) sabColors.glassElevatedBottom else sabColors.glassBottom
    val borderStart = accentBorder?.copy(alpha = 0.75f) ?: sabColors.glassBorderHighlight
    val borderEnd = accentBorder?.copy(alpha = 0.25f) ?: sabColors.glassBorderEdge

    return this
        .clip(shape)
        .drawWithCache {
            val radiusPx = cornerRadius.toPx()
            val fillBrush = Brush.verticalGradient(colors = listOf(topColor, bottomColor))
            val borderBrush = Brush.linearGradient(colors = listOf(borderStart, borderEnd))
            val strokePx = 1.dp.toPx()
            val topHighlight = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, sabColors.glassSheen, Color.Transparent)
            )
            onDrawBehind {
                drawRoundRect(
                    brush = fillBrush,
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
                drawRoundRect(
                    brush = borderBrush,
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = strokePx)
                )
                drawLine(
                    brush = topHighlight,
                    start = Offset(size.width * 0.10f, strokePx),
                    end = Offset(size.width * 0.90f, strokePx),
                    strokeWidth = strokePx
                )
            }
        }
}
