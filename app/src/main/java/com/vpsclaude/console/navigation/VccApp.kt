package com.vpsclaude.console.navigation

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
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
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
fun VccApp(openConversationId: String?, onConversationOpened: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onTab = Tab.entries.any { destination.isTab(it) }
    val wide = LocalConfiguration.current.screenWidthDp >= 600

    // Opening a conversation from a notification.
    LaunchedEffect(openConversationId) {
        if (openConversationId != null) {
            nav.navigate(ChatRoute(openConversationId)) { launchSingleTop = true }
            onConversationOpened()
        }
    }

    Scaffold(
        containerColor = Vcc.colors.background,
        bottomBar = {
            if (onTab && !wide) {
                NavigationBar(containerColor = Vcc.colors.surface, contentColor = Vcc.colors.textSecondary) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = destination.isTab(tab),
                            onClick = { nav.switchTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label), style = Vcc.type.metadata) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Vcc.colors.textPrimary, selectedTextColor = Vcc.colors.textPrimary,
                                indicatorColor = Vcc.colors.accentGlow,
                                unselectedIconColor = Vcc.colors.textMuted, unselectedTextColor = Vcc.colors.textMuted,
                            ),
                        )
                    }
                }
            }
        },
        // Full-screen pages manage their own insets through their Scaffold.
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Row(Modifier.fillMaxSize()) {
            if (onTab && wide) {
                NavigationRail(containerColor = Vcc.colors.surface, modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
                    Tab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = destination.isTab(tab),
                            onClick = { nav.switchTab(tab.route) },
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
                    // Tabs: below the status bar and above the bottom bar. Full-screen pages handle their own insets.
                    .then(if (onTab && !wide) Modifier.padding(padding).windowInsetsPadding(WindowInsets.statusBars) else Modifier)
                    .then(if (onTab && wide) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier),
            ) {
                VccNavHost(nav)
            }
        }
    }
}

@Composable
private fun VccNavHost(nav: NavHostController) {
    NavHost(nav, startDestination = ServersRoute) {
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
            )
        }
        composable<NewSessionRoute> {
            NewSessionScreen(
                onBack = nav::popBackStack,
                onStarted = { id -> nav.navigate(ChatRoute(id)) { popUpTo<NewSessionRoute> { inclusive = true } } },
            )
        }
        composable<ChatRoute> { ChatScreen(onBack = nav::popBackStack, onManageHostKeys = { nav.navigate(KnownHostsRoute) }) }
        composable<FilePreviewRoute> { FilePreviewScreen(onBack = nav::popBackStack) }
        composable<KnownHostsRoute> { KnownHostsScreen(onBack = nav::popBackStack) }
        composable<AboutRoute> { AboutScreen(onBack = nav::popBackStack) }
    }
}
