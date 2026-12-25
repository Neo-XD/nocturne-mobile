package com.nocturne.music.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nocturne.music.R
import com.nocturne.music.auth.GoogleAccountSession
import com.nocturne.music.data.settings.AppSettings
import com.nocturne.music.ui.squareglass.liquidGlass as squareLiquidGlass
import com.nocturne.music.ui.squareglass.rememberSquareGlassConfig
import com.nocturne.music.ui.squareglass.shapes.ContinuousRoundedRectangle

/**
 * In-window blurred Liquid Glass dropdown for the top-bar account/settings button.
 * Rendered inside the Activity window (not a separate Popup) so Square's real
 * Liquid Glass engine blurs and refracts the live page behind it.
 */
@Composable
fun TopBarAccountMenuOverlay(
    googleAccounts: List<GoogleAccountSession>,
    activeAccountId: String?,
    signedIn: Boolean,
    reduceDynamicBlur: Boolean,
    onDismiss: () -> Unit,
    onSelectAccount: (GoogleAccountSession) -> Unit,
    onSwitchOrSignIn: () -> Unit,
    onOpenDeviceLink: () -> Unit,
    onOpenListenTogether: () -> Unit,
    onOpenSettings: () -> Unit,
    onSignOut: (() -> Unit)? = null,
    musicSource: String = "ytm",
    onSelectMusicSource: ((String) -> Unit)? = null,
) {
    val uiStyle = com.nocturne.music.ui.theme.LocalUiStyle.current
    val isNocturneUi = uiStyle == com.nocturne.music.data.settings.UiStyle.NOCTURNE
    val userRadius = com.nocturne.music.ui.theme.LocalCornerRadiusDp.current.dp
    val glassActive = !isNocturneUi && LocalLiquidGlassEnabled.current && isGlassSupported() && !reduceDynamicBlur
    val glassConfig = rememberSquareGlassConfig()
    val shape = if (isNocturneUi) RoundedCornerShape(userRadius) else ContinuousRoundedRectangle(22.dp)
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(92f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (glassActive) 0.16f else 0.30f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + scaleIn(
                initialScale = 0.92f,
                transformOrigin = TransformOrigin(1f, 0f),
            ),
            exit = fadeOut() + scaleOut(
                targetScale = 0.92f,
                transformOrigin = TransformOrigin(1f, 0f),
            ),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = TopBarContentHeight + 4.dp, end = 14.dp),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 240.dp, max = 290.dp)
                    .clip(shape)
                    .then(
                        if (glassActive) {
                            Modifier
                                .squareLiquidGlass(
                                    config = glassConfig,
                                    shape = shape,
                                    blurRadiusDp = glassConfig.blurRadius,
                                    highlightAlpha = 0.34f,
                                    backdropScale = 0.5f,
                                )
                                .background(
                                    MaterialTheme.colorScheme.surface.copy(
                                        alpha = (glassConfig.surfaceOpacity * 0.30f).coerceIn(0.10f, 0.36f),
                                    ),
                                    shape,
                                )
                                .border(
                                    width = 0.75.dp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                                    shape = shape,
                                )
                        } else if (isNocturneUi) {
                            Modifier
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f), shape)
                                .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f), shape)
                        } else {
                            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(vertical = 8.dp),
            ) {
                if (onSelectMusicSource != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("ytm" to "YouTube Music", "spotify" to "Spotify · Exp").forEach { (id, label) ->
                            val active = musicSource == id
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        when {
                                            active && id == "spotify" -> Color(0xFF1DB954)
                                            active -> MaterialTheme.colorScheme.primary
                                            else -> Color.Transparent
                                        },
                                    )
                                    .clickable {
                                        if (!active) onSelectMusicSource(id)
                                        onDismiss()
                                    }
                                    .padding(vertical = 7.dp, horizontal = 6.dp),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = when {
                                        active && id == "spotify" -> Color.Black
                                        active -> MaterialTheme.colorScheme.onPrimary
                                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 14.dp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    )
                }

                if (googleAccounts.isNotEmpty()) {
                    googleAccounts.forEach { acc ->
                        val isCurrent = acc.accountId == activeAccountId
                        AccountMenuRow(
                            icon = if (isCurrent) Icons.Rounded.Check else Icons.Rounded.Person,
                            iconTint = if (isCurrent) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            label = acc.name.ifBlank { acc.email.ifBlank { "Account" } },
                            bold = isCurrent,
                            onClick = {
                                onDismiss()
                                onSelectAccount(acc)
                            },
                        )
                    }
                }

                AccountMenuRow(
                    icon = Icons.Rounded.SwitchAccount,
                    iconTint = MaterialTheme.colorScheme.onSurface,
                    label = stringResource(if (signedIn) R.string.top_bar_switch_account else R.string.sign_in),
                    onClick = {
                        onDismiss()
                        onSwitchOrSignIn()
                    },
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 14.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                )

                AccountMenuRow(
                    icon = Icons.Rounded.Devices,
                    iconTint = MaterialTheme.colorScheme.onSurface,
                    label = stringResource(R.string.top_bar_nocturne_sync),
                    onClick = {
                        onDismiss()
                        onOpenDeviceLink()
                    },
                )
                AccountMenuRow(
                    icon = Icons.Rounded.Group,
                    iconTint = MaterialTheme.colorScheme.onSurface,
                    label = stringResource(R.string.listen_together),
                    onClick = {
                        onDismiss()
                        onOpenListenTogether()
                    },
                )
                AccountMenuRow(
                    icon = Icons.Rounded.Settings,
                    iconTint = MaterialTheme.colorScheme.onSurface,
                    label = stringResource(R.string.settings),
                    onClick = {
                        onDismiss()
                        onOpenSettings()
                    },
                )
                if (signedIn && onSignOut != null) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 14.dp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    )
                    AccountMenuRow(
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        iconTint = Color(0xFFF87171),
                        label = stringResource(R.string.sign_out),
                        onClick = {
                            onDismiss()
                            onSignOut()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountMenuRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    bold: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
