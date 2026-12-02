package com.vpsclaude.console.feature

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.vpsclaude.console.R
import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.domain.model.MessageStatus
import com.vpsclaude.console.domain.repository.SettingsRepository
import com.vpsclaude.console.feature.chat.ChatUiState
import com.vpsclaude.console.feature.chat.ChatViewModel
import com.vpsclaude.console.testing.FakeChatRepository
import com.vpsclaude.console.testing.FakeConnectionRepository
import com.vpsclaude.console.testing.FakeConversationRepository
import com.vpsclaude.console.testing.MainDispatcherRule
import com.vpsclaude.console.testing.conversation
import com.vpsclaude.console.testing.FakeServerRepository
import com.vpsclaude.console.testing.FakeRemoteFileRepository
import com.vpsclaude.console.testing.server
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private class FakeSettings : SettingsRepository {
        override val settings = MutableStateFlow(AppSettings())
        override suspend fun update(transform: (AppSettings) -> AppSettings) = settings.update(transform)
    }

    private val convs = FakeConversationRepository()
    private val chat = FakeChatRepository(convs)
    private val conns = FakeConnectionRepository()

    private suspend fun vm(): ChatViewModel {
        convs.upsertConversation(conversation("c1", serverId = 1))
        return ChatViewModel(SavedStateHandle(mapOf("conversationId" to "c1")), convs, chat, conns, FakeSettings(), FakeServerRepository(listOf(server(1))), FakeRemoteFileRepository())
    }

    private fun msg(id: String, role: MessageRole, status: MessageStatus, content: String = "x") =
        ChatMessage(id, "c1", role, content, timestamp = id.hashCode().toLong(), status = status, toolName = "Bash", toolInput = """{"command":"ls"}""")

    @Test fun `opening the chat connects to its server`() = runTest {
        vm()
        assertEquals(listOf(1L), conns.connectCalls)
    }

    @Test fun `unknown conversation is reported as not found`() = runTest {
        val vm = ChatViewModel(SavedStateHandle(mapOf("conversationId" to "missing")), convs, chat, conns, FakeSettings(), FakeServerRepository(listOf(server(1))), FakeRemoteFileRepository())
        vm.state.test { assertEquals(ChatUiState.NotFound, expectMostRecentItem()) }
    }

    @Test fun `send passes the trimmed prompt once and clears the input`() = runTest {
        val vm = vm()
        vm.state.test {
            assertTrue((expectMostRecentItem() as ChatUiState.Ready).canSend)
            vm.setInput("  explain this repo  ")
            vm.send()
            assertEquals(listOf("c1" to "explain this repo"), chat.sent)
            assertEquals("", vm.input.value)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `a failed send keeps the prompt and is not retried`() = runTest {
        chat.sendFailure = IllegalStateException("network")
        val vm = vm()
        vm.state.test {
            expectMostRecentItem()
            vm.messages.test {
                vm.setInput("hello")
                vm.send()
                assertEquals(R.string.error_generic, awaitItem().resId)
            }
            assertEquals("hello", vm.input.value)
            assertTrue(chat.sent.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `a pending permission blocks new prompts until answered`() = runTest {
        val vm = vm()
        convs.upsertMessage(msg("p1", MessageRole.PERMISSION, MessageStatus.PENDING))
        vm.state.test {
            val s = expectMostRecentItem() as ChatUiState.Ready
            assertFalse(s.canSend)
            assertEquals("p1", s.pendingPermission?.id)
            vm.setInput("go on")
            vm.send()
            assertTrue(chat.sent.isEmpty())

            vm.approve(s.pendingPermission!!).join()
            assertEquals(listOf("p1"), chat.approved)
            assertTrue(chat.rejected.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `nothing is approved without an explicit tap`() = runTest {
        vm()
        convs.upsertMessage(msg("p1", MessageRole.PERMISSION, MessageStatus.PENDING))
        assertTrue(chat.approved.isEmpty())
    }

    @Test fun `cannot send while disconnected or while a turn runs`() = runTest {
        val vm = vm()
        vm.state.test {
            conns.stateMap.value = mapOf(1L to ConnectionState.Disconnected)
            assertFalse((expectMostRecentItem() as ChatUiState.Ready).canSend)
            conns.stateMap.value = mapOf(1L to ConnectionState.Connected(1))
            chat.active.value = setOf("c1")
            val s = expectMostRecentItem() as ChatUiState.Ready
            assertTrue(s.running)
            assertFalse(s.canSend)
            vm.cancel().join()
            assertEquals(1, chat.cancelled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `retry only refills the input`() = runTest {
        val vm = vm()
        vm.retry(msg("u1", MessageRole.USER, MessageStatus.ERROR, "do it"))
        assertEquals("do it", vm.input.value)
        assertTrue(chat.sent.isEmpty())
    }

    @Test fun `system markers map to localized strings`() {
        assertEquals(R.string.chat_cancelled, ChatViewModel.systemText("@cancelled"))
        assertEquals(R.string.chat_session_restored, ChatViewModel.systemText("@session_restored"))
        assertEquals(R.string.chat_folder_missing, ChatViewModel.systemText("@exited 98"))
        assertEquals(R.string.error_claude_missing, ChatViewModel.systemText("@exited 127"))
        assertEquals(R.string.chat_exited, ChatViewModel.systemText("@exited 1"))
        assertNull(ChatViewModel.systemText("bash: claude: command not found"))
    }
}

class ChatHelpersTest {
    @Test fun `uploaded file names are made safe and never overwrite`() {
        assertEquals("my_photo__1_.jpg", ChatViewModel.safeFileName("my photo (1).jpg"))
        assertEquals("passwd", ChatViewModel.safeFileName("../../etc/passwd"))
        assertEquals("file", ChatViewModel.safeFileName("..."))
        assertEquals("a-2.txt", ChatViewModel.uniqueName("a.txt", setOf("a.txt")))
        assertEquals("a-3.txt", ChatViewModel.uniqueName("a.txt", setOf("a.txt", "a-2.txt")))
        assertEquals("Makefile-2", ChatViewModel.uniqueName("Makefile", setOf("Makefile")))
    }

    @Test fun `line diff keeps common lines and marks changes`() {
        val d = com.vpsclaude.console.feature.chat.lineDiff("a\nb\nc", "a\nB\nc\nd")
        assertEquals(listOf("=a", "-b", "+B", "=c", "+d"), d.map {
            when (it.kind) { com.vpsclaude.console.feature.chat.DiffKind.SAME -> "="; com.vpsclaude.console.feature.chat.DiffKind.ADDED -> "+"; else -> "-" } + it.text
        })
    }

    @Test fun `edit and todo tool inputs are understood`() {
        val diff = com.vpsclaude.console.feature.chat.fileDiff("Edit", """{"file_path":"/a","old_string":"x","new_string":"y"}""")!!
        assertEquals(2, diff.size)
        val todos = com.vpsclaude.console.feature.chat.todos("TodoWrite", """{"todos":[{"content":"Write tests","status":"completed"},{"content":"Ship","status":"pending"}]}""")!!
        assertEquals(listOf("Write tests", "Ship"), todos.map { it.text })
        assertNull(com.vpsclaude.console.feature.chat.fileDiff("Bash", """{"command":"ls"}"""))
    }
}
