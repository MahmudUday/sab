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
import androidx.compose.material3.AlertDialog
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
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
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

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlassSurface(
                    cornerRadius = 20.dp,
                    elevated = true,
                    accentBorder = if (isManagementMode) sabColors.accent else null
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onTitleTap
                    )
                    .testTag("brand_title_tap_target"),
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(sabColors.accentSoft, sabColors.accent)
                                )
                            )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "SAB ELECTROPLATERS",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 17.dp, top = 2.dp)
                )
            }

            AnimatedVisibility(
                visible = isManagementMode,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    color = sabColors.accentContainer.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, sabColors.accent.copy(alpha = 0.8f)),
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .testTag("management_mode_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AdminPanelSettings,
                            contentDescription = "Management Mode Active",
                            tint = sabColors.accentSoft,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "MANAGE",
                            style = MaterialTheme.typography.labelSmall,
                            color = sabColors.accentSoft
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmployeeAvatar(
    fullName: String,
    photoPath: String?,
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
            .ifBlank { "SE" }
    }

    val photoFile = remember(photoPath) {
        photoPath?.let { File(it) }?.takeIf { it.exists() }
    }
    val photoStamp = remember(photoFile) {
        photoFile?.lastModified() ?: 0L
    }
    val targetPx = with(LocalDensity.current) { size.roundToPx().coerceIn(96, 320) }
    val avatarShape = remember(size) {
        RoundedCornerShape(if (size >= 72.dp) 22.dp else 15.dp)
    }

    Box(modifier = modifier.size(size)) {
        if (photoFile != null) {
            val context = LocalContext.current
            val imageRequest = remember(photoPath, photoStamp, targetPx) {
                ImageRequest.Builder(context)
                    .data(photoFile)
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
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(sabColors.glassBorderHighlight, sabColors.glassBorderEdge)
                        ),
                        shape = avatarShape
                    )
            )
        } else {
            val avatarBrush = remember(sabColors.accentContainer, sabColors.accent) {
                Brush.linearGradient(
                    colors = listOf(
                        sabColors.accentContainer.copy(alpha = 0.95f),
                        sabColors.accent.copy(alpha = 0.22f)
                    )
                )
            }
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(avatarShape)
                    .background(brush = avatarBrush)
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(sabColors.glassBorderHighlight, sabColors.accent.copy(alpha = 0.35f))
                        ),
                        shape = avatarShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    style = if (size >= 72.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                    color = sabColors.accentSoft,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (needsVerification) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(15.dp)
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
        color = bg.copy(alpha = 0.92f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Text(
            text = status.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun EmployeeRowCard(
    employee: EmployeeEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onQuickEditClick: (() -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val sabColors = SabTheme.colors
    LiquidGlassCard(
        shape = MaterialTheme.shapes.medium,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("employee_card_${employee.employeeId}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EmployeeAvatar(
                    fullName = employee.fullName,
                    photoPath = employee.photoPath,
                    size = 50.dp,
                    needsVerification = employee.needsVerification
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = sabColors.accentContainer.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "ID ${employee.employeeId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = sabColors.accentSoft,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (employee.needsVerification) {
                            Surface(
                                color = sabColors.verificationAmberContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "VERIFY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = sabColors.verificationAmber,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = employee.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    val subtitle = remember(employee.designation, employee.department) {
                        listOf(employee.designation, employee.department)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                            .ifBlank { "No designation" }
                    }

                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusBadge(status = employee.status)
                        if (onQuickEditClick == null) {
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = "View profile",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (onQuickEditClick != null) {
                        IconButton(
                            onClick = onQuickEditClick,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("quick_edit_employee_${employee.employeeId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Edit ${employee.fullName}",
                                tint = sabColors.accentSoft,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            if (trailingAction != null) {
                Spacer(modifier = Modifier.size(10.dp))
                trailingAction()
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
                    .size(58.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(sabColors.accentContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = sabColors.accentSoft,
                    modifier = Modifier.size(28.dp)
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
                    shape = RoundedCornerShape(14.dp),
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
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isDestructive) Icons.Outlined.ErrorOutline else Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    tint = if (isDestructive) sabColors.statusTerminated else sabColors.accentSoft,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) sabColors.statusTerminated else sabColors.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("dialog_confirm_button")
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("dialog_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}
