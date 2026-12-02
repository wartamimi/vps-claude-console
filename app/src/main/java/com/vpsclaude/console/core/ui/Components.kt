package com.vpsclaude.console.core.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UserMessages
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.IconSize
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.domain.model.ConnectionState

/** Top bar shared by full-screen pages. */
@Composable
fun AppTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            Column {
                Text(title, style = Vcc.type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(subtitle, style = Vcc.type.metadata, color = Vcc.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Vcc.colors.background,
            titleContentColor = Vcc.colors.textPrimary,
            navigationIconContentColor = Vcc.colors.textPrimary,
            actionIconContentColor = Vcc.colors.textSecondary,
        ),
    )
}

/** Large title used at the top of the main tabs. */
@Composable
fun ScreenHeader(title: String, subtitle: String? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Vcc.type.screenTitle, color = Vcc.colors.textPrimary)
            if (subtitle != null) {
                Spacer(Modifier.size(2.dp))
                Text(subtitle, style = Vcc.type.metadata, color = Vcc.colors.textMuted)
            }
        }
        trailing()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = Vcc.type.label,
        color = Vcc.colors.textMuted,
        modifier = modifier.padding(horizontal = Spacing.screenGutter, vertical = Spacing.xs),
    )
}

/** Raised card: tonal surface plus a hairline border. [highlighted] adds the accent ring and glow. */
@Composable
fun VccCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    highlighted: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(Spacing.md),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Vcc.colors
    val border = if (highlighted) BorderStroke(1.dp, c.accent.copy(alpha = 0.55f)) else BorderStroke(1.dp, c.border)
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = if (onClick != null) modifier.pressScale(interaction, 0.985f) else modifier,
        interactionSource = interaction,
        shape = Shapes.card,
        color = c.surfaceRaised,
        contentColor = c.textPrimary,
        border = border,
        shadowElevation = if (c.isDark) 0.dp else 1.dp,
        onClick = onClick ?: {},
        enabled = onClick != null,
    ) {
        Box {
            if (highlighted) {
                Box(Modifier.matchParentSize().background(c.accentGlow.copy(alpha = c.accentGlow.alpha * 0.5f)))
            }
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

enum class PillStyle { Primary, Secondary, Danger }

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PillStyle = PillStyle.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val c = Vcc.colors
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val onClickWithFeedback = { haptics.tick(); onClick() }
    val content: @Composable RowScope.() -> Unit = {
        if (loading) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = LocalContentColorFor(style))
            Spacer(Modifier.width(Spacing.xs))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(IconSize.md))
            Spacer(Modifier.width(Spacing.xs))
        }
        Text(text, style = Vcc.type.label.copy(fontSize = Vcc.type.body.fontSize))
    }
    when (style) {
        PillStyle.Primary -> Button(
            onClick = onClickWithFeedback, enabled = enabled && !loading, shape = Shapes.pill,
            modifier = modifier.pressScale(interaction).heightIn(min = Spacing.minTouch), interactionSource = interaction,
            colors = ButtonDefaults.buttonColors(containerColor = c.buttonPrimary, contentColor = c.buttonText),
            contentPadding = PaddingValues(horizontal = Spacing.lg), content = content,
        )
        PillStyle.Secondary -> OutlinedButton(
            onClick = onClickWithFeedback, enabled = enabled && !loading, shape = Shapes.pill,
            modifier = modifier.pressScale(interaction).heightIn(min = Spacing.minTouch), interactionSource = interaction,
            border = BorderStroke(1.dp, c.border),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.textPrimary),
            contentPadding = PaddingValues(horizontal = Spacing.lg), content = content,
        )
        PillStyle.Danger -> Button(
            onClick = onClickWithFeedback, enabled = enabled && !loading, shape = Shapes.pill,
            modifier = modifier.pressScale(interaction).heightIn(min = Spacing.minTouch), interactionSource = interaction,
            colors = ButtonDefaults.buttonColors(containerColor = c.danger, contentColor = c.background),
            contentPadding = PaddingValues(horizontal = Spacing.lg), content = content,
        )
    }
}

@Composable
private fun LocalContentColorFor(style: PillStyle): Color = when (style) {
    PillStyle.Primary -> Vcc.colors.buttonText
    PillStyle.Secondary -> Vcc.colors.textPrimary
    PillStyle.Danger -> Vcc.colors.background
}

/** Coloured dot + label for a connection state. Colour is never the only signal: the label says it. */
@Composable
fun ConnectionStatus(state: ConnectionState, modifier: Modifier = Modifier, compact: Boolean = false) {
    val c = Vcc.colors
    val color = when (state) {
        is ConnectionState.Connected -> c.success
        ConnectionState.Connecting, is ConnectionState.Reconnecting -> c.accent
        ConnectionState.Disconnected -> c.textMuted
        is ConnectionState.HostKeyUnknown -> c.warning
        else -> c.danger
    }
    val label = stringResource(UserMessages.forState(state))
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        StatusDot(color = color, pulsing = state.isBusy)
        if (!compact) {
            Spacer(Modifier.width(Spacing.xs))
            Text(
                if (state is ConnectionState.Reconnecting) "$label ${state.attempt}/${state.maxAttempts}" else label,
                style = Vcc.type.metadata, color = c.textSecondary,
            )
        }
    }
}

@Composable
fun StatusDot(color: Color, pulsing: Boolean = false, size: Dp = 8.dp) {
    val alpha = if (pulsing) {
        val t = rememberInfiniteTransition(label = "pulse")
        val a by t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulseAlpha")
        a
    } else 1f
    val animated by androidx.compose.animation.animateColorAsState(color, label = "statusDot")
    Box(Modifier.size(size).alpha(alpha).clip(CircleShape).background(animated))
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = Spacing.xl, vertical = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(Vcc.colors.accentGlow),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = Vcc.colors.accent, modifier = Modifier.size(28.dp)) }
        Text(title, style = Vcc.type.sectionTitle, color = Vcc.colors.textPrimary, textAlign = TextAlign.Center)
        Text(message, style = Vcc.type.body, color = Vcc.colors.textMuted, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.size(Spacing.xs))
            PillButton(actionLabel, onAction)
        }
    }
}

@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    offline: Boolean = false,
) {
    EmptyState(
        icon = if (offline) Icons.Outlined.CloudOff else Icons.Outlined.ErrorOutline,
        title = stringResource(R.string.error_title),
        message = message,
        modifier = modifier,
        actionLabel = onRetry?.let { stringResource(R.string.action_retry) },
        onAction = onRetry,
    )
}

@Composable
fun LoadingState(modifier: Modifier = Modifier, label: String? = null) {
    Column(
        modifier.fillMaxSize().padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = Vcc.colors.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
        if (label != null) {
            Spacer(Modifier.size(Spacing.sm))
            Text(label, style = Vcc.type.metadata, color = Vcc.colors.textMuted)
        }
    }
}

/** Confirmation for anything destructive. The confirm button names the action. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = Vcc.type.sectionTitle) },
        text = { Text(message, style = Vcc.type.body, color = Vcc.colors.textSecondary) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmLabel, color = if (destructive) Vcc.colors.danger else Vcc.colors.accent, style = Vcc.type.bodyStrong)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel), color = Vcc.colors.textSecondary) } },
        containerColor = Vcc.colors.surfaceRaised,
        shape = Shapes.panel,
    )
}

@Composable
fun VccTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supporting: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    secret: Boolean = false,
    monospace: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = Vcc.colors.textMuted) } },
        supportingText = supporting?.let { { Text(it) } },
        isError = isError,
        singleLine = singleLine,
        minLines = minLines,
        textStyle = if (monospace) Vcc.type.code else Vcc.type.body,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboardType, autoCorrectEnabled = !secret && !monospace),
        trailingIcon = trailing,
        shape = Shapes.input,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Vcc.colors.accent,
            unfocusedBorderColor = Vcc.colors.border,
            focusedLabelColor = Vcc.colors.accent,
            cursorColor = Vcc.colors.accent,
        ),
    )
}

/** A full-width settings-style row with a title, optional subtitle and trailing content. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp)
            .padding(horizontal = Spacing.screenGutter, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Vcc.colors.textSecondary, modifier = Modifier.size(IconSize.lg))
            Spacer(Modifier.width(Spacing.md))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Vcc.type.body, color = Vcc.colors.textPrimary)
            if (subtitle != null) Text(subtitle, style = Vcc.type.metadata, color = Vcc.colors.textMuted)
        }
        trailing()
    }
}

/** Small rounded tag, e.g. for "tmux 3.4" or "Terminal". */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, color: Color = Vcc.colors.textSecondary) {
    Text(
        text,
        style = Vcc.type.metadata,
        color = color,
        modifier = modifier
            .clip(Shapes.pill)
            .border(1.dp, Vcc.colors.border, Shapes.pill)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics { contentDescription = text },
    )
}

/** A row of mutually exclusive options (provider, permission mode, ...). Scrolls sideways when they do not fit. */
@Composable
fun <T> ChoiceChips(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val bg by androidx.compose.animation.animateColorAsState(if (on) Vcc.colors.accent.copy(alpha = 0.16f) else Color.Transparent, label = "chipBg")
            Text(
                label,
                style = Vcc.type.label.copy(fontSize = Vcc.type.metadata.fontSize),
                color = if (on) Vcc.colors.accent else Vcc.colors.textSecondary,
                modifier = Modifier
                    .clip(Shapes.pill)
                    .background(bg)
                    .border(1.dp, if (on) Vcc.colors.accent.copy(alpha = 0.6f) else Vcc.colors.border, Shapes.pill)
                    .clickable(role = Role.RadioButton) { if (!on) { haptics.tick(); onSelect(value) } }
                    .heightIn(min = 40.dp)
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            )
        }
    }
}

/** One-field dialog (rename, new folder, ...) styled like every other dialog in the app. */
@Composable
fun InputDialog(
    title: String,
    initial: String,
    label: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    monospace: Boolean = false,
    errorFor: (String) -> String? = { null },
) {
    var value by remember { androidx.compose.runtime.mutableStateOf(initial) }
    val error = if (value.isEmpty()) null else errorFor(value)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = Vcc.type.sectionTitle) },
        text = { VccTextField(value, { value = it }, label, monospace = monospace, isError = error != null, supporting = error) },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.trim()); onDismiss() }, enabled = value.isNotBlank() && error == null) {
                Text(stringResource(R.string.action_save), color = Vcc.colors.accent, style = Vcc.type.bodyStrong)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel), color = Vcc.colors.textSecondary) } },
        containerColor = Vcc.colors.surfaceRaised,
        shape = Shapes.panel,
    )
}
