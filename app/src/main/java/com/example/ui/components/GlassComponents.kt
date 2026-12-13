package com.example.ui.components

import androidx.compose.animation.animateContentSize

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.SabTheme

/**
 * Draws a cached, GPU-cheap monochrome ambient backdrop behind Liquid Glass surfaces.
 * Uses zero real-time blur or offscreen render passes for 120Hz/144Hz smoothness.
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
                val topOrb = Brush.radialGradient(
                    colors = listOf(sabColors.ambientPrimaryOrb, Color.Transparent),
                    center = Offset(size.width * 0.86f, size.height * 0.05f),
                    radius = size.maxDimension * 0.48f
                )
                val bottomOrb = Brush.radialGradient(
                    colors = listOf(sabColors.ambientSecondaryOrb, Color.Transparent),
                    center = Offset(size.width * 0.14f, size.height * 0.80f),
                    radius = size.maxDimension * 0.42f
                )
                // A restrained teal accent adds depth without blur, layers, or per-frame animation.
                val accentOrb = Brush.radialGradient(
                    colors = listOf(Color(0x2034D399), Color.Transparent),
                    center = Offset(size.width * 0.92f, size.height * 0.58f),
                    radius = size.maxDimension * 0.30f
                )
                onDrawBehind {
                    drawRect(brush = topOrb)
                    drawRect(brush = bottomOrb)
                    drawRect(brush = accentOrb)
                }
            },
        content = content
    )
}

/**
 * Single-pass GPU-cached iPhone-inspired Liquid Glass card using translucent vertical depth gradient,
 * brushed 0.75dp silver specular hairline border, and crisp top edge light reflection.
 * Zero real-time blur or heavy shadow render passes for rock-solid 120Hz/144Hz scrolling.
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
    val bottomColor = containerTint?.copy(alpha = (containerTint.alpha * 0.86f).coerceIn(0f, 1f))
        ?: if (elevated) sabColors.glassElevatedBottom else sabColors.glassBottom

    val borderStart = accentBorderColor?.copy(alpha = 0.65f) ?: sabColors.glassBorderHighlight
    val borderEnd = accentBorderColor?.copy(alpha = 0.20f) ?: sabColors.glassBorderEdge
    val sheenColor = sabColors.glassSheen

    val baseModifier = modifier
        .animateContentSize()
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val fillBrush = Brush.verticalGradient(colors = listOf(topColor, bottomColor))
            val borderBrush = Brush.linearGradient(
                colors = listOf(borderStart, borderEnd),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            val strokePx = 0.75.dp.toPx()
            val topHighlight = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, sheenColor, Color.Transparent)
            )
            onDrawWithContent {
                drawOutline(outline = outline, brush = fillBrush)
                drawContent()
                drawOutline(
                    outline = outline,
                    brush = borderBrush,
                    style = Stroke(width = strokePx)
                )
                drawLine(
                    brush = topHighlight,
                    start = Offset(size.width * 0.08f, strokePx),
                    end = Offset(size.width * 0.92f, strokePx),
                    strokeWidth = strokePx * 0.9f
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
 * Lightweight rounded glass surface modifier for custom Box/Row containers (search dock, nav capsule, headers).
 */
@Composable
fun Modifier.liquidGlassSurface(
    cornerRadius: Dp = 18.dp,
    elevated: Boolean = false,
    accentBorder: Color? = null
): Modifier {
    val sabColors = SabTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    val topColor = if (elevated) sabColors.glassElevatedTop else sabColors.glassTop
    val bottomColor = if (elevated) sabColors.glassElevatedBottom else sabColors.glassBottom
    val borderStart = accentBorder?.copy(alpha = 0.65f) ?: sabColors.glassBorderHighlight
    val borderEnd = accentBorder?.copy(alpha = 0.20f) ?: sabColors.glassBorderEdge
    val sheenColor = sabColors.glassSheen

    return this
        .clip(shape)
        .drawWithCache {
            val radiusPx = cornerRadius.toPx()
            val fillBrush = Brush.verticalGradient(colors = listOf(topColor, bottomColor))
            val borderBrush = Brush.linearGradient(
                colors = listOf(borderStart, borderEnd),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            val strokePx = 0.75.dp.toPx()
            val topHighlight = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, sheenColor, Color.Transparent)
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
                    start = Offset(size.width * 0.08f, strokePx),
                    end = Offset(size.width * 0.92f, strokePx),
                    strokeWidth = strokePx * 0.9f
                )
            }
        }
}

/**
 * Cohesive monochrome Liquid Glass modal dialog container replacing default AlertDialog surfaces.
 */
@Composable
fun SabGlassDialog(
    onDismissRequest: () -> Unit,
    accentBorderColor: Color? = null,
    dismissOnClickOutside: Boolean = true,
    dismissOnBackPress: Boolean = true,
    title: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = dismissOnClickOutside,
            usePlatformDefaultWidth = false
        )
    ) {
        LiquidGlassCard(
            shape = MaterialTheme.shapes.extraLarge,
            elevated = true,
            accentBorderColor = accentBorderColor,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 520.dp)
                .heightIn(max = 680.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                title()
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                )
                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    content = content
                )

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
        }
    }
}
