package com.vpsclaude.console.feature

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.TmuxSession
import com.vpsclaude.console.feature.sessions.SessionsListState
import com.vpsclaude.console.feature.sessions.SessionsViewModel
import com.vpsclaude.console.feature.sessions.chooseServer
import com.vpsclaude.console.testing.FakeChatRepository
import com.vpsclaude.console.testing.FakeConnectionRepository
import com.vpsclaude.console.testing.FakeConversationRepository
import com.vpsclaude.console.testing.FakeServerRepository
import com.vpsclaude.console.testing.FakeSessionRepository
import com.vpsclaude.console.testing.MainDispatcherRule
import com.vpsclaude.console.testing.server
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SessionsViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun session(name: String, activity: Long) = TmuxSession(name, 1, 0, 1, activity, "/srv")

    @Test fun `prefers the requested server, then the first connected one`() {
        val list = listOf(server(1) to ConnectionState.Disconnected, server(2) to ConnectionState.Connected(1))
        assertEquals(2L, chooseServer(null, list))
        assertEquals(1L, chooseServer(1, list))
        assertEquals(2L, chooseServer(99, list))
        assertEquals(null, chooseServer(null, emptyList()))
    }

    @Test fun `states follow the connection and the remote list`() = runTest {
        val conns = FakeConnectionRepository()
        val sessions = FakeSessionRepository()
        val convs = FakeConversationRepository()
        val vm = SessionsViewModel(SavedStateHandle(), FakeServerRepository(listOf(server(1))), conns, sessions, convs, FakeChatRepository(convs))
        vm.state.test {
            assertEquals(SessionsListState.NotConnected, expectMostRecentItem().list)
            conns.stateMap.value = mapOf(1L to ConnectionState.Connected(1))
            assertEquals(SessionsListState.Empty, expectMostRecentItem().list)

            sessions.sessions += listOf(session("vcc-old-aaaaaa", 10), session("vcc-new-bbbbbb", 20))
            vm.refresh()
            val ok = expectMostRecentItem().list as SessionsListState.Success
            assertEquals(listOf("vcc-new-bbbbbb", "vcc-old-aaaaaa"), ok.items.map { it.session.name })

            sessions.failure = IllegalStateException("boom")
            vm.refresh()
            assertTrue(expectMostRecentItem().list is SessionsListState.Error)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `opening an unknown session adopts it into a conversation`() = runTest {
        val conns = FakeConnectionRepository().apply { stateMap.value = mapOf(1L to ConnectionState.Connected(1)) }
        val sessions = FakeSessionRepository().apply { this.sessions += session("work", 5) }
        val convs = FakeConversationRepository()
        val vm = SessionsViewModel(SavedStateHandle(), FakeServerRepository(listOf(server(1))), conns, sessions, convs, FakeChatRepository(convs))
        vm.state.test {
            val ok = expectMostRecentItem().list as SessionsListState.Success
            vm.openConversation.test {
                vm.open(ok.items.single())
                assertEquals("adopted-work", awaitItem())
            }
            cancelAndIgnoreRemainingEvents()
        }
    }
}
