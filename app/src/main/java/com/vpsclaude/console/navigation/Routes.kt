package com.vpsclaude.console.navigation

import kotlinx.serialization.Serializable

// Top-level tabs. A serverId of 0 means "pick the first connected server".
@Serializable data object ServersRoute
@Serializable data class SessionsRoute(val serverId: Long = 0)
@Serializable data class FilesRoute(val serverId: Long = 0)
@Serializable data object HistoryRoute
@Serializable data object SettingsRoute

// Full-screen pages.
@Serializable data class ServerEditRoute(val serverId: Long = 0)
@Serializable data class ServerDetailRoute(val serverId: Long)
@Serializable data class ClaudeSetupRoute(val serverId: Long)
@Serializable data class NewSessionRoute(val serverId: Long)
@Serializable data class ChatRoute(val conversationId: String)
@Serializable data class FilePreviewRoute(val serverId: Long, val path: String)
@Serializable data object KnownHostsRoute
@Serializable data object AboutRoute
