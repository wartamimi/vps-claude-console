package com.vpsclaude.console.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Non-sensitive preferences only. Secrets never go through DataStore. */
@Singleton
class SettingsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
) : SettingsRepository {

    private object Keys {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic_color")
        val language = stringPreferencesKey("language")
        val connectTimeout = intPreferencesKey("connect_timeout")
        val keepAlive = intPreferencesKey("keep_alive")
        val autoReconnect = booleanPreferencesKey("auto_reconnect")
        val maxAttempts = intPreferencesKey("max_reconnect_attempts")
        val autoScroll = booleanPreferencesKey("auto_scroll")
        val codeFont = intPreferencesKey("code_font")
        val chatMode = stringPreferencesKey("chat_mode")
        val toolDetails = booleanPreferencesKey("tool_details")
        val partial = booleanPreferencesKey("partial_text")
        val notify = booleanPreferencesKey("notify_turns")
        val onboarding = booleanPreferencesKey("onboarding_completed")
        val prompts = stringPreferencesKey("saved_prompts")
    }

    override val settings: Flow<AppSettings> = context.settingsStore.data.map { it.toSettings() }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsStore.edit { prefs ->
            val s = transform(prefs.toSettings())
            prefs[Keys.theme] = s.themeMode.name
            prefs[Keys.dynamic] = s.dynamicColor
            prefs[Keys.language] = s.language.name
            prefs[Keys.connectTimeout] = s.connectTimeoutSeconds.coerceIn(5, 120)
            prefs[Keys.keepAlive] = s.keepAliveSeconds.coerceIn(0, 300)
            prefs[Keys.autoReconnect] = s.autoReconnect
            prefs[Keys.maxAttempts] = s.maxReconnectAttempts.coerceIn(1, 30)
            prefs[Keys.autoScroll] = s.autoScroll
            prefs[Keys.codeFont] = s.codeFontSizeSp.coerceIn(10, 20)
            prefs[Keys.chatMode] = s.defaultChatMode.name
            prefs[Keys.toolDetails] = s.showToolDetails
            prefs[Keys.partial] = s.streamPartialText
            prefs[Keys.notify] = s.notifyWhenTurnFinishes
            prefs[Keys.onboarding] = s.onboardingCompleted
            val prompts = s.savedPrompts
            if (prompts == null) prefs.remove(Keys.prompts)
            else prefs[Keys.prompts] = prompts.map { it.trim().replace(SEP, ' ') }.filter { it.isNotEmpty() }.take(20).joinToString(SEP.toString())
        }
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            themeMode = enumOr(this[Keys.theme], d.themeMode),
            dynamicColor = this[Keys.dynamic] ?: d.dynamicColor,
            language = enumOr(this[Keys.language], d.language),
            connectTimeoutSeconds = this[Keys.connectTimeout] ?: d.connectTimeoutSeconds,
            keepAliveSeconds = this[Keys.keepAlive] ?: d.keepAliveSeconds,
            autoReconnect = this[Keys.autoReconnect] ?: d.autoReconnect,
            maxReconnectAttempts = this[Keys.maxAttempts] ?: d.maxReconnectAttempts,
            autoScroll = this[Keys.autoScroll] ?: d.autoScroll,
            codeFontSizeSp = this[Keys.codeFont] ?: d.codeFontSizeSp,
            defaultChatMode = enumOr(this[Keys.chatMode], d.defaultChatMode),
            showToolDetails = this[Keys.toolDetails] ?: d.showToolDetails,
            streamPartialText = this[Keys.partial] ?: d.streamPartialText,
            notifyWhenTurnFinishes = this[Keys.notify] ?: d.notifyWhenTurnFinishes,
            onboardingCompleted = this[Keys.onboarding] ?: d.onboardingCompleted,
            savedPrompts = this[Keys.prompts]?.split(SEP)?.filter { it.isNotEmpty() },
        )
    }

    private companion object { const val SEP = '\u001F' }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: default
}
