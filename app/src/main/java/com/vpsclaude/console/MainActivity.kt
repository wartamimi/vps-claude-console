package com.vpsclaude.console

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.animation.AnticipateInterpolator
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.animation.doOnEnd
import androidx.core.os.LocaleListCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.core.designsystem.VccTheme
import com.vpsclaude.console.domain.model.AppLanguage
import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.domain.model.ThemeMode
import com.vpsclaude.console.domain.repository.SettingsRepository
import com.vpsclaude.console.navigation.VccApp
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository

    /** Conversation to open when launched from a "Claude finished" notification. */
    private val pendingConversation = mutableStateOf<String?>(null)

    /** Null until the stored settings are read, so the splash covers the first read and nothing flickers. */
    private val loadedSettings = mutableStateOf<AppSettings?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { loadedSettings.value == null }
        splash.setOnExitAnimationListener { provider ->
            // The animated mark zooms out and fades as the app appears.
            // Some OEM builds (ColorOS, MIUI) return no icon view here; then the splash only fades.
            val icon = runCatching { provider.iconView }.getOrNull()
            val fade = ObjectAnimator.ofFloat(provider.view, View.ALPHA, 1f, 0f)
            val animators = buildList {
                add(fade)
                if (icon != null) {
                    add(ObjectAnimator.ofFloat(icon, View.SCALE_X, 1f, 1.6f))
                    add(ObjectAnimator.ofFloat(icon, View.SCALE_Y, 1f, 1.6f))
                }
            }
            AnimatorSet().apply {
                playTogether(animators)
                duration = 380L
                interpolator = AnticipateInterpolator(1.2f)
                doOnEnd { runCatching { provider.remove() } }
                start()
            }
        }
        pendingConversation.value = intent?.getStringExtra(EXTRA_CONVERSATION_ID)
        setContent {
            val settingsOrNull by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
            LaunchedEffect(settingsOrNull) { loadedSettings.value = settingsOrNull }
            val settings = settingsOrNull ?: AppSettings()
            val scope = rememberCoroutineScope()
            LaunchedEffect(settings.language) { if (settingsOrNull != null) applyLanguage(settings.language) }

            val dark = when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            // Light status-bar icons on the dark theme and dark icons on the light theme.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }

            VccTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor, codeFontSizeSp = settings.codeFontSizeSp) {
                if (settingsOrNull != null) {
                    VccApp(
                        openConversationId = pendingConversation.value,
                        onConversationOpened = { pendingConversation.value = null },
                        showOnboarding = !settings.onboardingCompleted,
                        onOnboardingDone = { scope.launch { settingsRepository.update { it.copy(onboardingCompleted = true) } } },
                    )
                }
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
