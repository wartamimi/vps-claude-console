package com.vpsclaude.console.feature.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.PillButton
import com.vpsclaude.console.core.ui.rememberHaptics
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private data class Page(val icon: ImageVector, val title: Int, val body: Int, val points: List<Int> = emptyList(), val code: String? = null)

private val pages = listOf(
    Page(Icons.Outlined.Terminal, R.string.onboarding_welcome_title, R.string.onboarding_welcome_body),
    Page(
        Icons.Outlined.Dns, R.string.onboarding_server_title, R.string.onboarding_server_body,
        code = "sudo apt install -y tmux\ncurl -fsSL https://claude.ai/install.sh | bash\nclaude",
    ),
    Page(
        Icons.Outlined.Shield, R.string.onboarding_security_title, R.string.onboarding_security_body,
        points = listOf(R.string.onboarding_security_point_keys, R.string.onboarding_security_point_fingerprint, R.string.onboarding_security_point_permissions),
    ),
    Page(Icons.Outlined.RocketLaunch, R.string.onboarding_ready_title, R.string.onboarding_ready_body),
)

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val last = pager.currentPage == pages.lastIndex
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.drop(1).collect { haptics.tick() } }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Vcc.colors.accentGlow.copy(alpha = Vcc.colors.accentGlow.alpha * 0.6f), Vcc.colors.background, Vcc.colors.background)),
        ),
    ) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs), horizontalArrangement = Arrangement.End) {
                if (!last) TextButton(onClick = onDone) { Text(stringResource(R.string.action_skip), color = Vcc.colors.textSecondary) }
                else Spacer(Modifier.height(48.dp))
            }
            HorizontalPager(pager, Modifier.weight(1f)) { index ->
                // Parallax: content drifts and fades with the swipe.
                val offset = (pager.currentPage - index) + pager.currentPageOffsetFraction
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        alpha = 1f - kotlin.math.abs(offset).coerceIn(0f, 1f) * 0.7f
                        translationX = offset * size.width * 0.25f
                    },
                    contentAlignment = Alignment.Center,
                ) { PageContent(pages[index]) }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = Spacing.md), horizontalArrangement = Arrangement.Center) {
                repeat(pages.size) { i ->
                    val selected = i == pager.currentPage
                    val w by animateDpAsState(if (selected) 24.dp else 8.dp, label = "dotWidth")
                    val color by animateColorAsState(if (selected) Vcc.colors.accent else Vcc.colors.border, label = "dotColor")
                    Box(Modifier.padding(horizontal = 3.dp).height(8.dp).width(w).clip(Shapes.pill).background(color))
                }
            }
            AnimatedContent(
                targetState = last,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                label = "cta",
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md),
            ) { isLast ->
                PillButton(
                    text = stringResource(if (isLast) R.string.onboarding_start else R.string.action_next),
                    onClick = { if (isLast) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun PageContent(page: Page) {
    val float = rememberInfiniteTransition(label = "float")
    val dy by float.animateFloat(-6f, 6f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "dy")
    val glow by float.animateFloat(0.85f, 1.1f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "glow")
    Column(
        Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Box(Modifier.size(140.dp).graphicsLayer { translationY = dy.dp.toPx() }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(140.dp).graphicsLayer { scaleX = glow; scaleY = glow }.clip(CircleShape).background(Vcc.colors.accentGlow))
            Box(Modifier.size(88.dp).clip(CircleShape).background(Vcc.colors.surfaceRaised), contentAlignment = Alignment.Center) {
                Icon(page.icon, contentDescription = null, tint = Vcc.colors.accent, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(stringResource(page.title), style = Vcc.type.screenTitle, color = Vcc.colors.textPrimary, textAlign = TextAlign.Center)
        Text(stringResource(page.body), style = Vcc.type.body, color = Vcc.colors.textSecondary, textAlign = TextAlign.Center)
        page.points.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 7.dp).size(6.dp).clip(CircleShape).background(Vcc.colors.accent))
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(p), style = Vcc.type.body, color = Vcc.colors.textPrimary)
            }
        }
        page.code?.let {
            SelectionContainer {
                Text(it, style = Vcc.type.code, color = Vcc.colors.textPrimary,
                    modifier = Modifier.fillMaxWidth().clip(Shapes.small).background(Vcc.colors.codeBackground).padding(Spacing.sm))
            }
        }
    }
}
