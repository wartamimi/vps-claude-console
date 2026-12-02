package com.vpsclaude.console

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.core.designsystem.VccTheme
import com.vpsclaude.console.domain.model.AppLanguage
import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.domain.repository.SettingsRepository
import com.vpsclaude.console.navigation.VccApp
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository

    /** Conversation to open when launched from a "Claude finished" notification. */
    private val pendingConversation = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        pendingConversation.value = intent?.getStringExtra(EXTRA_CONVERSATION_ID)
        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            LaunchedEffect(settings.language) { applyLanguage(settings.language) }
            VccTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor, codeFontSizeSp = settings.codeFontSizeSp) {
                VccApp(
                    openConversationId = pendingConversation.value,
                    onConversationOpened = { pendingConversation.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_CONVERSATION_ID)?.let { pendingConversation.value = it }
    }

    private fun applyLanguage(language: AppLanguage) {
        val wanted = if (language == AppLanguage.SYSTEM) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(language.tag)
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != wanted.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(wanted)
        }
    }

    companion object {
        const val EXTRA_CONVERSATION_ID = "conversation_id"
    }
}
