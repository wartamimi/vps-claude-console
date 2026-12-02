package com.vpsclaude.console.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import com.vpsclaude.console.core.designsystem.VccTheme
import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.ClaudeInfo
import com.vpsclaude.console.domain.model.ClaudeLoginState
import com.vpsclaude.console.domain.model.ClaudeProvider
import com.vpsclaude.console.domain.model.ClaudeProviderConfig
import com.vpsclaude.console.domain.model.GitInfo
import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.domain.model.MessageStatus
import com.vpsclaude.console.domain.model.ServerCapabilities
import com.vpsclaude.console.domain.model.ThemeMode
import com.vpsclaude.console.domain.model.TmuxInfo
import com.vpsclaude.console.domain.repository.ClaudeSetupRepository
import com.vpsclaude.console.domain.repository.SettingsRepository
import com.vpsclaude.console.feature.chat.ChatScreen
import com.vpsclaude.console.feature.chat.ChatViewModel
import com.vpsclaude.console.feature.history.HistoryScreen
import com.vpsclaude.console.feature.history.HistoryViewModel
import com.vpsclaude.console.feature.onboarding.OnboardingScreen
import com.vpsclaude.console.feature.servers.ClaudeSetupScreen
import com.vpsclaude.console.feature.servers.ClaudeSetupViewModel
import com.vpsclaude.console.feature.servers.ServerDetailScreen
import com.vpsclaude.console.feature.servers.ServerDetailViewModel
import com.vpsclaude.console.feature.servers.ServersScreen
import com.vpsclaude.console.feature.servers.ServersViewModel
import com.vpsclaude.console.feature.settings.AboutScreen
import com.vpsclaude.console.testing.FakeChatRepository
import com.vpsclaude.console.testing.FakeConnectionRepository
import com.vpsclaude.console.testing.FakeConversationRepository
import com.vpsclaude.console.testing.FakeRemoteFileRepository
import com.vpsclaude.console.testing.FakeServerRepository
import com.vpsclaude.console.testing.conversation
import com.vpsclaude.console.testing.server
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders each main screen with sample data, in dark and light, and writes PNGs to
 * `app/build/screenshots` for review. Runs only with `-Pvcc.screenshots` (see app/build.gradle.kts).
 * The data here is clearly sample data for pictures; nothing is presented to users as real.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi", application = Application::class)
class ScreenshotTest(private val mode: ThemeMode) {

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun modes() = listOf(arrayOf<Any>(ThemeMode.DARK), arrayOf<Any>(ThemeMode.LIGHT))
    }

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File(System.getProperty("vcc.screenshotDir") ?: "build/screenshots").apply { mkdirs() }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        // A manual clock keeps endless animations and polling loops from blocking idleness.
        compose.mainClock.autoAdvance = false
        compose.setContent { VccTheme(themeMode = mode) { content() } }
        repeat(15) { compose.mainClock.advanceTimeBy(100) }
        compose.waitForIdle()
        // Draw the window's views into a software canvas; PixelCopy-based capture is not available here.
        var captured: Bitmap? = null
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            captured = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        val bitmap = checkNotNull(captured)
        File(outDir, "${name}_${mode.name.lowercase()}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private class Settings : SettingsRepository {
        override val settings = MutableStateFlow(AppSettings())
        override suspend fun update(transform: (AppSettings) -> AppSettings) = settings.update(transform)
    }

    private class Setup : ClaudeSetupRepository {
        override suspend fun providerConfig(serverId: Long) =
            ClaudeProviderConfig(ClaudeProvider.THIRD_PARTY, baseUrl = "https://api.example.com/anthropic", model = "example-model", keyHint = "…a1b2")
        override suspend fun saveProvider(serverId: Long, provider: ClaudeProvider, baseUrl: String?, model: String?, key: String?) = Unit
        override suspend fun install(serverId: Long) = true to ""
        override suspend fun update(serverId: Long) = true to ""
        override fun loginState(serverId: Long) = MutableStateFlow<ClaudeLoginState>(ClaudeLoginState.Idle)
        override suspend fun startLogin(serverId: Long) = Unit
        override suspend fun submitLoginCode(serverId: Long, code: String) = Unit
        override suspend fun cancelLogin(serverId: Long) = Unit
    }

    private val caps = ServerCapabilities(
        tmux = TmuxInfo(true, "3.4", "/usr/bin/tmux"),
        claude = ClaudeInfo(true, "/home/ubuntu/.local/bin/claude", "2.1.0", supportsStreamJson = true, supportsPartialMessages = true),
        homeDirectory = "/home/ubuntu",
        canSudoWithoutPassword = false,
    )

    private fun connections() = FakeConnectionRepository().also { it.caps = caps }
    private fun servers() = FakeServerRepository(listOf(server(1, "Production VPS"), server(2, "Staging")))

    @Test fun onboarding() = shoot("01_onboarding") { OnboardingScreen(onDone = {}) }

    @Test fun servers_list() {
        val vm = ServersViewModel(servers(), connections())
        shoot("02_servers") { ServersScreen({}, {}, {}, {}, {}, viewModel = vm) }
    }

    @Test fun server_detail() {
        val convs = FakeConversationRepository()
        val vm = ServerDetailViewModel(SavedStateHandle(mapOf("serverId" to 1L)), servers(), connections(), FakeChatRepository(convs))
        shoot("03_server_detail") { ServerDetailScreen({}, {}, {}, {}, {}, {}, viewModel = vm) }
    }

    @Test fun claude_setup() {
        val vm = ClaudeSetupViewModel(SavedStateHandle(mapOf("serverId" to 1L)), Setup(), connections())
        shoot("04_claude_setup") { ClaudeSetupScreen(onBack = {}, viewModel = vm) }
    }

    @Test fun chat_empty() {
        val convs = FakeConversationRepository().apply { serverName = "Production VPS" }
        runBlocking { convs.upsertConversation(conversation("c1", title = "New chat")) }
        val vm = ChatViewModel(SavedStateHandle(mapOf("conversationId" to "c1")), convs, FakeChatRepository(convs), connections(), Settings(), servers(), FakeRemoteFileRepository())
        shoot("05_chat_empty") { ChatScreen(onBack = {}, onManageHostKeys = {}, viewModel = vm) }
    }

    @Test fun chat_turn() {
        val convs = FakeConversationRepository().apply { serverName = "Production VPS" }
        val chat = FakeChatRepository(convs).apply { git = GitInfo("main", 2) }
        runBlocking {
            convs.upsertConversation(conversation("c1", title = "Email validation"))
            sampleTurn().forEach { convs.upsertMessage(it) }
        }
        val vm = ChatViewModel(SavedStateHandle(mapOf("conversationId" to "c1")), convs, chat, connections(), Settings(), servers(), FakeRemoteFileRepository())
        shoot("06_chat_turn") { ChatScreen(onBack = {}, onManageHostKeys = {}, viewModel = vm) }
    }

    @Test fun history() {
        val convs = FakeConversationRepository().apply { serverName = "Production VPS" }
        runBlocking {
            convs.upsertConversation(conversation("c1", title = "Email validation", updatedAt = 3))
            convs.upsertConversation(conversation("c2", title = "Fix the deploy script", updatedAt = 2))
            convs.upsertConversation(conversation("c3", title = "Explain this repo", updatedAt = 1))
            sampleTurn().forEach { convs.upsertMessage(it) }
        }
        shoot("07_history") { HistoryScreen(onOpen = {}, viewModel = HistoryViewModel(convs)) }
    }

    @Test fun about() = shoot("08_about") { AboutScreen(onBack = {}) }

    private fun sampleTurn(): List<ChatMessage> {
        var t = 0L
        fun m(role: MessageRole, content: String, status: MessageStatus = MessageStatus.COMPLETE, tool: String? = null, input: String? = null, result: String? = null) =
            ChatMessage("m${++t}", "c1", role, content, timestamp = t, status = status, toolName = tool, toolUseId = tool?.let { "t$t" }, toolInput = input, toolResult = result)
        return listOf(
            m(MessageRole.USER, "Add email validation to the signup form"),
            m(MessageRole.ASSISTANT, "I'll check the form first, then add a **validator** and a test."),
            m(MessageRole.TOOL, "", tool = "TodoWrite", input = """{"todos":[{"content":"Read the signup form","status":"completed"},{"content":"Add the email validator","status":"in_progress"},{"content":"Run the tests","status":"pending"}]}"""),
            m(MessageRole.TOOL, "", tool = "Edit", input = """{"file_path":"src/signup.ts","old_string":"if (!email) return false","new_string":"if (!email) return false\nif (!EMAIL_RE.test(email)) return false"}""", result = "The file was updated."),
            m(MessageRole.TOOL, "", tool = "Bash", input = """{"command":"npm test -- signup"}""", result = "PASS  src/signup.test.ts\n  ✓ rejects a missing email\n  ✓ rejects an invalid email"),
            m(MessageRole.PERMISSION, "Claude wants to use Bash", status = MessageStatus.PENDING, tool = "Bash", input = """{"command":"git push origin main"}"""),
            m(MessageRole.SYSTEM, "@stats duration_ms=42000 cost_usd=0.0312 turns=4 input=18400 output=920"),
        )
    }
}
