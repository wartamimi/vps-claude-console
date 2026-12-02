package com.vpsclaude.console.domain.model

enum class ThemeMode { SYSTEM, DARK, LIGHT }

enum class AppLanguage(val tag: String) { SYSTEM(""), ENGLISH("en"), INDONESIAN("in") }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val connectTimeoutSeconds: Int = 15,
    val keepAliveSeconds: Int = 15,
    val autoReconnect: Boolean = true,
    val maxReconnectAttempts: Int = 8,
    val autoScroll: Boolean = true,
    val codeFontSizeSp: Int = 13,
    val defaultChatMode: ChatMode = ChatMode.STRUCTURED,
    val showToolDetails: Boolean = false,
    val streamPartialText: Boolean = true,
    val notifyWhenTurnFinishes: Boolean = true,
    /** Set once the first-launch introduction has been finished or skipped. */
    val onboardingCompleted: Boolean = false,
    /** Quick prompts shown above the chat input. Null means "use the built-in, translated defaults". */
    val savedPrompts: List<String>? = null,
)
