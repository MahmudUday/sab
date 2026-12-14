package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.model.Department
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.ui.theme.SabNumericBadgeStyle
import com.example.ui.theme.SabTheme
import java.io.File

@Composable
fun BrandHeader(
    subtitle: String,
    isManagementMode: Boolean,
    onTitleTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(26.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                        sabColors.accentContainer.copy(alpha = 0.38f)
                    )
                )
            )
            .border(
                BorderStroke(1.dp, Brush.linearGradient(
                    colors = listOf(sabColors.glassBorderHighlight, sabColors.accent.copy(alpha = 0.26f), sabColors.glassBorderEdge)
                )),
                shape
            )
            .padding(horizontal = 17.dp, vertical = 15.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(sabColors.accent.copy(alpha = 0.13f))
                    .border(1.dp, sabColors.accent.copy(alpha = 0.28f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Badge,
                    contentDescription = null,
                    tint = sabColors.accent,
                    modifier = Modifier.size(23.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onTitleTap
                    )
                    .testTag("brand_title_tap_target"),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "SAB • PEOPLE OPERATIONS",
                    style = MaterialTheme.typography.labelSmall,
                    color = sabColors.accent,
                    maxLines = 1
                )
                Text(
                    text = "Electroplating SAB",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AnimatedVisibility(visible = isManagementMode, enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    color = sabColors.accent.copy(alpha = 0.13f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.8.dp, sabColors.accent.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null,
                            tint = sabColors.accent, modifier = Modifier.size(14.dp))
                        Text("OWNER", style = SabNumericBadgeStyle, color = sabColors.accent)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(11.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(7.dp).clip(CircleShape).background(sabColors.statusActive)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Outlined.ChevronRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
fun EmployeeAvatar(
    fullName: String,
    photoPath: String?,
    remotePhotoUrl: String? = null,
    size: Dp = 48.dp,
    needsVerification: Boolean = false,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    val initials = remember(fullName) {
        fullName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "ES" }
    }

    val photoFile = remember(photoPath) {
        photoPath?.let { File(it) }?.takeIf { it.exists() }
    }
    val photoStamp = remember(photoFile) {
        photoFile?.lastModified() ?: 0L
    }
    val cleanRemoteUrl = remember(remotePhotoUrl) {
        remotePhotoUrl?.trim()?.takeIf { it.startsWith("https://") }
    }
    val imageModelData: Any? = photoFile ?: cleanRemoteUrl

    val targetPx = with(LocalDensity.current) { size.roundToPx().coerceIn(96, 320) }
    val avatarShape = remember(size) {
        RoundedCornerShape(if (size >= 72.dp) 22.dp else 13.dp)
    }
    val borderBrush = remember(sabColors.glassBorderHighlight, sabColors.glassBorderEdge) {
        Brush.linearGradient(
            colors = listOf(sabColors.glassBorderHighlight, sabColors.glassBorderEdge)
        )
    }
    val avatarBgTop = MaterialTheme.colorScheme.surfaceContainerHigh
    val avatarBgBottom = MaterialTheme.colorScheme.surfaceContainer
    val avatarBrush = remember(avatarBgTop, avatarBgBottom) {
        Brush.verticalGradient(colors = listOf(avatarBgTop, avatarBgBottom))
    }

    Box(modifier = modifier.size(size)) {
        // Initials base layer stays underneath so remote images load smoothly without flash
        Box(
            modifier = Modifier
                .size(size)
                .clip(avatarShape)
                .background(brush = avatarBrush)
                .border(width = 0.75.dp, brush = borderBrush, shape = avatarShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials,
                style = if (size >= 72.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                color = sabColors.silver,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (imageModelData != null) {
            val context = LocalContext.current
            val imageRequest = remember(imageModelData, photoStamp, targetPx) {
                ImageRequest.Builder(context)
                    .data(imageModelData)
                    .size(targetPx)
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = "Photo of $fullName",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(avatarShape)
                    .border(width = 0.75.dp, brush = borderBrush, shape = avatarShape)
            )
        }

        if (needsVerification) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(sabColors.verificationAmber)
                    .border(1.5.dp, MaterialTheme.colorScheme.background, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = "Needs verification",
                    tint = MaterialTheme.colorScheme.background,
                    modifier = Modifier.size(9.dp)
                )
            }
        }
    }
}

@Composable
fun StatusBadge(
    status: EmploymentStatus,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    val (bg, fg) = when (status) {
        EmploymentStatus.ACTIVE -> sabColors.statusActiveContainer to sabColors.statusActive
        EmploymentStatus.RESIGNED -> sabColors.statusResignedContainer to sabColors.statusResigned
        EmploymentStatus.TERMINATED -> sabColors.statusTerminatedContainer to sabColors.statusTerminated
    }

    Surface(
        color = bg.copy(alpha = 0.78f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(0.8.dp, fg.copy(alpha = 0.42f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(fg)
            )
            Text(
                text = status.label.uppercase(),
                style = SabNumericBadgeStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                color = fg
            )
        }
    }
}

@Composable
fun EmployeeRowCard(
    employee: EmployeeEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSyncPending: Boolean = false,
    isSyncFailed: Boolean = false,
    onQuickEditClick: (() -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val sabColors = SabTheme.colors
    val shape = RoundedCornerShape(22.dp)
    LiquidGlassCard(
        shape = shape,
        elevated = true,
        accentBorderColor = sabColors.accent.copy(alpha = 0.24f),
        onClick = onClick,
        modifier = modifier.fillMaxWidth().testTag("employee_card_${employee.employeeId}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            sabColors.accent.copy(alpha = 0.075f),
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.01f),
                            Color(0xFF9666F5).copy(alpha = 0.035f)
                        )
                    )
                )
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.width(3.dp).height(72.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(sabColors.accent, Color(0xFF9666F5), sabColors.accent.copy(alpha = 0.35f))
                        )
                    )
            )
            EmployeeAvatar(
                fullName = employee.fullName,
                photoPath = employee.photoPath,
                remotePhotoUrl = employee.remotePhotoUrl,
                size = 58.dp,
                needsVerification = employee.needsVerification
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "ID ${employee.employeeId}",
                        style = SabNumericBadgeStyle,
                        color = sabColors.accent,
                        modifier = Modifier.clip(RoundedCornerShape(7.dp))
                            .background(sabColors.accent.copy(alpha = 0.11f))
                            .border(0.65.dp, sabColors.accent.copy(alpha = 0.25f), RoundedCornerShape(7.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                    if (employee.needsVerification) {
                        Text("VERIFY", style = SabNumericBadgeStyle, color = sabColors.verificationAmber)
                    }
                    if (isSyncFailed || isSyncPending) {
                        Text(
                            if (isSyncFailed) "SYNC FAILED" else "PENDING",
                            style = SabNumericBadgeStyle,
                            color = if (isSyncFailed) sabColors.statusTerminated else sabColors.verificationAmber
                        )
                    }
                }
                Text(
                    text = employee.fullName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val department = remember(employee.department) { Department.normalizeForDisplay(employee.department) }
                val subtitle = remember(employee.designation, department) {
                    listOf(employee.designation, department).filter { it.isNotBlank() }.joinToString(" • ")
                        .ifBlank { "No designation" }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                StatusBadge(status = employee.status)
                if (onQuickEditClick != null) {
                    IconButton(onClick = onQuickEditClick) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Quick edit",
                            tint = sabColors.accent, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Icon(Icons.Outlined.ChevronRight, contentDescription = "View profile",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                trailingAction?.invoke()
            }
        }
    }
}

@Composable
fun EmptyDirectoryNotice(
    icon: ImageVector = Icons.Outlined.Badge,
    title: String,
    description: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    LiquidGlassCard(
        shape = MaterialTheme.shapes.large,
        elevated = true,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(
                        width = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(14.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = sabColors.silver,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.size(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onActionClick != null) {
                Spacer(modifier = Modifier.size(16.dp))
                Button(
                    onClick = onActionClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("empty_state_action_button")
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun ConfirmationDialog(
    title: String,
    message: String,
    confirmText: String,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val sabColors = SabTheme.colors
    SabGlassDialog(
        onDismissRequest = onDismiss,
        accentBorderColor = if (isDestructive) sabColors.statusTerminated else null,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isDestructive) Icons.Outlined.ErrorOutline else Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    tint = if (isDestructive) sabColors.statusTerminated else sabColors.silver,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        content = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        actions = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("dialog_cancel_button")
            ) {
                Text("Cancel")
            }
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) sabColors.statusTerminated else sabColors.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("dialog_confirm_button")
            ) {
                Text(confirmText)
            }
        }
    )
}
