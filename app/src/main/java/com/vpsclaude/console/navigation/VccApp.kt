package com.vpsclaude.console.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.IconSize
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.ui.pressScale
import com.vpsclaude.console.core.ui.rememberHaptics
import com.vpsclaude.console.feature.onboarding.OnboardingScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.feature.chat.ChatScreen
import com.vpsclaude.console.feature.files.FilePreviewScreen
import com.vpsclaude.console.feature.files.FilesScreen
import com.vpsclaude.console.feature.history.HistoryScreen
import com.vpsclaude.console.feature.servers.ServerDetailScreen
import com.vpsclaude.console.feature.servers.ServerEditScreen
import com.vpsclaude.console.feature.servers.ServersScreen
import com.vpsclaude.console.feature.sessions.NewSessionScreen
import com.vpsclaude.console.feature.sessions.SessionsScreen
import com.vpsclaude.console.feature.settings.AboutScreen
import com.vpsclaude.console.feature.settings.KnownHostsScreen
import com.vpsclaude.console.feature.settings.SettingsScreen
import kotlin.reflect.KClass

private enum class Tab(val route: Any, val routeClass: KClass<*>, val label: Int, val icon: ImageVector) {
    SERVERS(ServersRoute, ServersRoute::class, R.string.tab_servers, Icons.Outlined.Dns),
    SESSIONS(SessionsRoute(), SessionsRoute::class, R.string.tab_sessions, Icons.Outlined.Layers),
    FILES(FilesRoute(), FilesRoute::class, R.string.tab_files, Icons.Outlined.Folder),
    HISTORY(HistoryRoute, HistoryRoute::class, R.string.tab_history, Icons.Outlined.History),
    SETTINGS(SettingsRoute, SettingsRoute::class, R.string.tab_settings, Icons.Outlined.Settings),
}

private fun NavDestination?.isTab(tab: Tab) = this?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true

private fun NavHostController.switchTab(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun VccApp(
    openConversationId: String?,
    onConversationOpened: () -> Unit,
    showOnboarding: Boolean,
    onOnboardingDone: () -> Unit,
) {
    AnimatedContent(
        targetState = showOnboarding,
        transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(250)) },
        label = "onboarding",
    ) { onboarding ->
        if (onboarding) OnboardingScreen(onDone = onOnboardingDone)
        else MainShell(openConversationId, onConversationOpened)
    }
}

@Composable
private fun MainShell(openConversationId: String?, onConversationOpened: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onTab = Tab.entries.any { destination.isTab(it) }
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val haptics = rememberHaptics()

    // Opening a conversation from a notification.
    LaunchedEffect(openConversationId) {
        if (openConversationId != null) {
            nav.navigate(ChatRoute(openConversationId)) { launchSingleTop = true }
            onConversationOpened()
        }
    }

    Box(Modifier.fillMaxSize().background(Vcc.colors.background)) {
        Row(Modifier.fillMaxSize()) {
            if (onTab && wide) {
                NavigationRail(containerColor = Vcc.colors.surface, modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
                    Tab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = destination.isTab(tab),
                            onClick = { haptics.tick(); nav.switchTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label), style = Vcc.type.metadata) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = Vcc.colors.textPrimary, indicatorColor = Vcc.colors.accentGlow,
                                unselectedIconColor = Vcc.colors.textMuted, unselectedTextColor = Vcc.colors.textMuted,
                            ),
                        )
                    }
                }
            }
            Box(
                Modifier.weight(1f).fillMaxSize()
                    // Tabs sit below the status bar; the pill bar floats over their bottom padding.
                    // Full-screen pages handle their own insets.
                    .then(if (onTab && !wide) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
                    .then(if (onTab && wide) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier),
            ) {
                VccNavHost(nav)
            }
        }
        AnimatedVisibility(
            visible = onTab && !wide,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            PillNavigationBar(
                selected = Tab.entries.firstOrNull { destination.isTab(it) },
                onSelect = { tab -> haptics.tick(); nav.switchTab(tab.route) },
            )
        }
    }
}

/** Floating pill: icons only, the selected tab grows to show its label. */
@Composable
private fun PillNavigationBar(selected: Tab?, onSelect: (Tab) -> Unit) {
    val c = Vcc.colors
    Box(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = Spacing.md, vertical = Spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = Shapes.pill,
            color = c.surfaceRaised,
            border = BorderStroke(1.dp, c.border),
            shadowElevation = 12.dp,
            tonalElevation = 0.dp,
        ) {
            Row(Modifier.padding(Spacing.xxs).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                Tab.entries.forEach { tab ->
                    val isSelected = tab == selected
                    val bg by animateColorAsState(if (isSelected) c.accentGlow else Color.Transparent, tween(250), label = "pillBg")
                    val fg by animateColorAsState(if (isSelected) c.textPrimary else c.textMuted, tween(250), label = "pillFg")
                    val interaction = remember { MutableInteractionSource() }
                    Row(
                        Modifier
                            .pressScale(interaction, 0.92f)
                            .clip(Shapes.pill)
                            .background(bg)
                            .selectable(
                                selected = isSelected,
                                onClick = { if (!isSelected) onSelect(tab) },
                                role = Role.Tab,
                                interactionSource = interaction,
                                indication = ripple(),
                            )
                            .heightIn(min = 48.dp)
                            .animateContentSize(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow))
                            .padding(horizontal = Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val label = stringResource(tab.label)
                        Icon(tab.icon, contentDescription = if (isSelected) null else label, tint = fg, modifier = Modifier.size(IconSize.lg))
                        if (isSelected) {
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = Vcc.type.label, color = fg, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VccNavHost(nav: NavHostController) {
    NavHost(
        nav,
        startDestination = ServersRoute,
        enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 } },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(180)) + slideOutHorizontally(tween(240)) { it / 12 } },
    ) {
        composable<ServersRoute> {
            ServersScreen(
                onAddServer = { nav.navigate(ServerEditRoute()) },
                onEditServer = { nav.navigate(ServerEditRoute(it)) },
                onOpenServer = { nav.navigate(ServerDetailRoute(it)) },
                onStartSession = { nav.navigate(NewSessionRoute(it)) },
                onManageHostKeys = { nav.navigate(KnownHostsRoute) },
            )
        }
        composable<SessionsRoute> {
            SessionsScreen(
                onNewSession = { nav.navigate(NewSessionRoute(it)) },
                onOpenConversation = { nav.navigate(ChatRoute(it)) },
                onAddServer = { nav.navigate(ServerEditRoute()) },
            )
        }
        composable<FilesRoute> {
            FilesScreen(
                onPreview = { id, path -> nav.navigate(FilePreviewRoute(id, path)) },
                onAddServer = { nav.navigate(ServerEditRoute()) },
            )
        }
        composable<HistoryRoute> { HistoryScreen(onOpen = { nav.navigate(ChatRoute(it)) }) }
        composable<SettingsRoute> {
            SettingsScreen(onKnownHosts = { nav.navigate(KnownHostsRoute) }, onAbout = { nav.navigate(AboutRoute) })
        }

        composable<ServerEditRoute> {
            ServerEditScreen(
                onBack = nav::popBackStack,
                onSaved = { id ->
                    val wasNew = it.toRoute<ServerEditRoute>().serverId == 0L
                    nav.popBackStack()
                    if (wasNew) nav.navigate(ServerDetailRoute(id))
                },
            )
        }
        composable<ServerDetailRoute> {
            ServerDetailScreen(
                onBack = nav::popBackStack,
                onEdit = { nav.navigate(ServerEditRoute(it)) },
                onStartSession = { nav.navigate(NewSessionRoute(it)) },
                onOpenSessions = { nav.switchTab(SessionsRoute(it)) },
                onOpenFiles = { nav.switchTab(FilesRoute(it)) },
                onManageHostKeys = { nav.navigate(KnownHostsRoute) },
                onManageClaude = { nav.navigate(ClaudeSetupRoute(it)) },
            )
        }
        composable<ClaudeSetupRoute> {
            com.vpsclaude.console.feature.servers.ClaudeSetupScreen(onBack = nav::popBackStack)
        }
        composable<NewSessionRoute> {
            NewSessionScreen(
                onBack = nav::popBackStack,
                onStarted = { id -> nav.navigate(ChatRoute(id)) { popUpTo<NewSessionRoute> { inclusive = true } } },
            )
        }
        composable<ChatRoute> {
            ChatScreen(
                onBack = nav::popBackStack,
                onManageHostKeys = { nav.navigate(KnownHostsRoute) },
                onManageClaude = { nav.navigate(ClaudeSetupRoute(it)) },
                onOpenChat = { id -> nav.navigate(ChatRoute(id)) { popUpTo<ChatRoute> { inclusive = true } } },
            )
        }
        composable<FilePreviewRoute> { FilePreviewScreen(onBack = nav::popBackStack) }
        composable<KnownHostsRoute> { KnownHostsScreen(onBack = nav::popBackStack) }
        composable<AboutRoute> { AboutScreen(onBack = nav::popBackStack) }
    }
}
