package com.vpsclaude.console.feature

import app.cash.turbine.test
import com.vpsclaude.console.R
import com.vpsclaude.console.domain.model.ConnectionErrorKind
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.HostKeyChallenge
import com.vpsclaude.console.feature.servers.ServersUiState
import com.vpsclaude.console.feature.servers.ServersViewModel
import com.vpsclaude.console.testing.FakeConnectionRepository
import com.vpsclaude.console.testing.FakeServerRepository
import com.vpsclaude.console.testing.MainDispatcherRule
import com.vpsclaude.console.testing.server
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ServersViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test fun `no servers is the empty state`() = runTest {
        val vm = ServersViewModel(FakeServerRepository(), FakeConnectionRepository())
        vm.uiState.test {
            assertEquals(ServersUiState.Empty, awaitItem())
        }
    }

    @Test fun `servers are listed with their connection state and the connected count`() = runTest {
        val conns = FakeConnectionRepository()
        conns.stateMap.value = mapOf(2L to ConnectionState.Connected(5))
        val vm = ServersViewModel(FakeServerRepository(listOf(server(1), server(2))), conns)
        vm.uiState.test {
            val s = awaitItem() as ServersUiState.Success
            assertEquals(2, s.servers.size)
            assertEquals(1, s.connectedCount)
            assertEquals(ConnectionState.Disconnected, s.servers.first { it.profile.id == 1L }.state)
        }
    }

    @Test fun `a failing repository shows the error state`() = runTest {
        val repo = FakeServerRepository().apply { failObserve = IllegalStateException("db") }
        val vm = ServersViewModel(repo, FakeConnectionRepository())
        vm.uiState.test {
            val s = awaitItem()
            assertTrue(s is ServersUiState.Error)
            assertEquals(R.string.error_load_servers, (s as ServersUiState.Error).message.resId)
        }
    }

    @Test fun `trusting a host key stores it before connecting`() = runTest {
        val conns = FakeConnectionRepository()
        val vm = ServersViewModel(FakeServerRepository(listOf(server(1))), conns)
        val challenge = HostKeyChallenge("h", 22, "ssh-ed25519", "SHA256:x", "AAAA")
        vm.trustAndConnect(1, challenge).join()
        assertEquals(listOf(challenge), conns.trusted)
        assertEquals(listOf(1L), conns.connectCalls)
    }

    @Test fun `delete disconnects and removes the server`() = runTest {
        val repo = FakeServerRepository(listOf(server(1)))
        val conns = FakeConnectionRepository().apply { stateMap.value = mapOf(1L to ConnectionState.Connected(1)) }
        val vm = ServersViewModel(repo, conns)
        vm.delete(1).join()
        assertTrue(repo.servers.value.isEmpty())
        assertEquals(ConnectionState.Disconnected, conns.stateMap.value[1L])
    }

    @Test fun `test result messages`() {
        assertEquals(R.string.test_connection_ok, ServersViewModel.testResultMessage(ConnectionState.Connected(1)).resId)
        assertEquals(R.string.error_auth_failed, ServersViewModel.testResultMessage(ConnectionState.AuthenticationFailed).resId)
        assertEquals(R.string.error_timeout, ServersViewModel.testResultMessage(ConnectionState.Error(ConnectionErrorKind.TIMEOUT)).resId)
    }
}
