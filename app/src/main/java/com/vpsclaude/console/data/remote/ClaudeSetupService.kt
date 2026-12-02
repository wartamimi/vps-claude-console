package com.vpsclaude.console.data.remote

import com.vpsclaude.console.core.common.ClaudeNotInstalledException
import com.vpsclaude.console.domain.model.ClaudeLoginState
import com.vpsclaude.console.domain.model.ClaudeProvider
import com.vpsclaude.console.domain.model.ClaudeProviderConfig
import com.vpsclaude.console.domain.repository.ClaudeSetupRepository
import com.vpsclaude.console.remote.claude.ClaudeLogin
import com.vpsclaude.console.remote.claude.ClaudeSetup
import com.vpsclaude.console.remote.tmux.TmuxManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ClaudeSetupService @Inject constructor(
    private val connections: ConnectionManager,
) : ClaudeSetupRepository {
    private val login = ConcurrentHashMap<Long, MutableStateFlow<ClaudeLoginState>>()

    private suspend fun setup(serverId: Long): ClaudeSetup =
        ClaudeSetup(connections.connection(serverId), connections.capabilities(serverId).homeDirectory)

    private suspend fun claudeLogin(serverId: Long): ClaudeLogin {
        val caps = connections.capabilities(serverId)
        val claude = caps.claude.path ?: throw ClaudeNotInstalledException()
        return ClaudeLogin(TmuxManager(connections.connection(serverId), caps.tmux.path ?: "tmux"), claude, caps.homeDirectory)
    }

    override suspend fun providerConfig(serverId: Long): ClaudeProviderConfig = setup(serverId).read()

    override suspend fun saveProvider(serverId: Long, provider: ClaudeProvider, baseUrl: String?, model: String?, key: String?) =
        setup(serverId).write(provider, baseUrl, model, key)

    override suspend fun install(serverId: Long): Pair<Boolean, String> {
        val r = setup(serverId).install()
        connections.capabilities(serverId, refresh = true)
        return r
    }

    override suspend fun update(serverId: Long): Pair<Boolean, String> {
        val claude = connections.capabilities(serverId).claude.path ?: throw ClaudeNotInstalledException()
        val r = setup(serverId).update(claude)
        connections.capabilities(serverId, refresh = true)
        return r
    }

    private fun state(serverId: Long) = login.getOrPut(serverId) { MutableStateFlow(ClaudeLoginState.Idle) }

    override fun loginState(serverId: Long): StateFlow<ClaudeLoginState> = state(serverId).asStateFlow()

    override suspend fun startLogin(serverId: Long) {
        val s = state(serverId)
        s.value = ClaudeLoginState.Starting
        s.value = try {
            when (val o = claudeLogin(serverId).start()) {
                is ClaudeLogin.Outcome.Link -> ClaudeLoginState.WaitingForCode(o.url)
                ClaudeLogin.Outcome.Done -> ClaudeLoginState.Success
                is ClaudeLogin.Outcome.Unrecognised -> ClaudeLoginState.Failed(o.screen.takeLast(1_500))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            ClaudeLoginState.Failed(e.message.orEmpty().take(300))
        }
    }

    override suspend fun submitLoginCode(serverId: Long, code: String) {
        val s = state(serverId)
        s.value = ClaudeLoginState.Verifying
        s.value = try {
            when (val o = claudeLogin(serverId).submitCode(code)) {
                ClaudeLogin.Outcome.Done -> ClaudeLoginState.Success
                is ClaudeLogin.Outcome.Unrecognised -> ClaudeLoginState.Failed(o.screen.takeLast(1_500))
                is ClaudeLogin.Outcome.Link -> ClaudeLoginState.WaitingForCode(o.url)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            ClaudeLoginState.Failed(e.message.orEmpty().take(300))
        }
    }

    override suspend fun cancelLogin(serverId: Long) {
        runCatching { claudeLogin(serverId).cancel() }
        state(serverId).value = ClaudeLoginState.Idle
    }
}
