package com.vpsclaude.console.feature.servers

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.domain.model.AuthMethod
import com.vpsclaude.console.domain.model.ServerCredentials
import com.vpsclaude.console.domain.model.ServerProfile
import com.vpsclaude.console.domain.repository.ServerRepository
import com.vpsclaude.console.remote.ssh.SshKeyGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Form state. Secret fields start empty when editing: an empty secret means "keep what is stored",
 * so stored secrets are never read back into the UI.
 */
data class ServerForm(
    val name: String = "",
    val host: String = "",
    val port: String = "22",
    val username: String = "",
    val authMethod: AuthMethod = AuthMethod.PRIVATE_KEY,
    val privateKey: String = "",
    val passphrase: String = "",
    val password: String = "",
    val defaultDirectory: String = "",
    val claudePath: String = "",
)

data class FormErrors(
    val name: Int? = null,
    val host: Int? = null,
    val port: Int? = null,
    val username: Int? = null,
    val secret: Int? = null,
) {
    val isEmpty get() = listOf(name, host, port, username, secret).all { it == null }
}

data class ServerEditUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val form: ServerForm = ServerForm(),
    val errors: FormErrors = FormErrors(),
    val hasStoredSecret: Boolean = false,
    val generatedPublicKey: String? = null,
    val generatedFingerprint: String? = null,
    val saving: Boolean = false,
    val savedId: Long? = null,
)

@HiltViewModel
class ServerEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val servers: ServerRepository,
) : ViewModel() {
    private val serverId: Long = savedStateHandle.get<Long>("serverId") ?: 0L
    private var original: ServerProfile? = null

    private val _state = MutableStateFlow(ServerEditUiState(isNew = serverId == 0L, loading = serverId != 0L))
    val state: StateFlow<ServerEditUiState> = _state.asStateFlow()

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        if (serverId != 0L) viewModelScope.launch {
            val p = servers.getServer(serverId)
            if (p == null) {
                _messages.send(UiMessage(R.string.error_server_not_found))
                _state.update { it.copy(loading = false) }
                return@launch
            }
            original = p
            _state.update {
                it.copy(
                    loading = false,
                    hasStoredSecret = servers.hasCredentials(serverId),
                    form = ServerForm(
                        name = p.name, host = p.host, port = p.port.toString(), username = p.username,
                        authMethod = p.authMethod, defaultDirectory = p.defaultDirectory.orEmpty(),
                        claudePath = p.claudePath.orEmpty(),
                    ),
                )
            }
        }
    }

    fun edit(transform: (ServerForm) -> ServerForm) = _state.update { it.copy(form = transform(it.form), errors = FormErrors()) }

    fun importPrivateKey(text: String) {
        if (!looksLikePrivateKey(text)) {
            viewModelScope.launch { _messages.send(UiMessage(R.string.error_invalid_key)) }
            return
        }
        edit { it.copy(privateKey = text.trim() + "\n") }
    }

    /** Generates an Ed25519 key on the device. The user must add the public key to authorized_keys. */
    fun generateKey() = viewModelScope.launch {
        val label = _state.value.form.name.ifBlank { "phone" }.replace(Regex("[^A-Za-z0-9._-]"), "-")
        val pair = withContext(Dispatchers.Default) { SshKeyGenerator.generateEd25519("vps-claude-console@$label") }
        _state.update {
            it.copy(
                form = it.form.copy(privateKey = pair.privateKeyOpenSsh, passphrase = "", authMethod = AuthMethod.PRIVATE_KEY),
                generatedPublicKey = pair.publicKeyOpenSsh,
                generatedFingerprint = pair.fingerprint,
            )
        }
    }

    fun save() {
        val s = _state.value
        val errors = validate(s.form, s.hasStoredSecret)
        if (!errors.isEmpty) {
            _state.update { it.copy(errors = errors) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val f = s.form
            val profile = ServerProfile(
                id = serverId,
                name = f.name.trim(),
                host = f.host.trim(),
                port = f.port.trim().toInt(),
                username = f.username.trim(),
                authMethod = f.authMethod,
                defaultDirectory = f.defaultDirectory.trim().ifEmpty { null },
                claudePath = f.claudePath.trim().ifEmpty { null },
                createdAt = original?.createdAt ?: System.currentTimeMillis(),
                lastConnectedAt = original?.lastConnectedAt,
            )
            val credentials = credentialsFor(f)
            val id = runCatching { servers.saveServer(profile, credentials) }.getOrElse {
                _state.update { st -> st.copy(saving = false) }
                _messages.send(UiMessage(R.string.error_save_server))
                return@launch
            }
            // Drop secrets from memory as soon as they are in the vault.
            _state.update { it.copy(saving = false, savedId = id, form = it.form.copy(privateKey = "", passphrase = "", password = "")) }
        }
    }

    companion object {
        private val HOST = Regex("^[A-Za-z0-9]([A-Za-z0-9.-]{0,251}[A-Za-z0-9])?$|^\\[?[0-9A-Fa-f:]+]?$")
        private val USER = Regex("^[a-z_][a-z0-9_.-]{0,31}\\$?$", RegexOption.IGNORE_CASE)

        fun looksLikePrivateKey(text: String): Boolean {
            val t = text.trim()
            return t.startsWith("-----BEGIN ") && t.contains("PRIVATE KEY-----") && t.contains("-----END ")
        }

        fun validate(f: ServerForm, hasStoredSecret: Boolean): FormErrors {
            val port = f.port.trim().toIntOrNull()
            val secretMissing = when (f.authMethod) {
                AuthMethod.PRIVATE_KEY -> f.privateKey.isBlank() && !hasStoredSecret
                AuthMethod.PASSWORD -> f.password.isEmpty() && !hasStoredSecret
            }
            return FormErrors(
                name = if (f.name.isBlank()) R.string.validation_required else null,
                host = when {
                    f.host.isBlank() -> R.string.validation_required
                    !HOST.matches(f.host.trim()) -> R.string.validation_host
                    else -> null
                },
                port = if (port == null || port !in 1..65535) R.string.validation_port else null,
                username = when {
                    f.username.isBlank() -> R.string.validation_required
                    !USER.matches(f.username.trim()) -> R.string.validation_username
                    else -> null
                },
                secret = when {
                    secretMissing && f.authMethod == AuthMethod.PRIVATE_KEY -> R.string.validation_key_required
                    secretMissing -> R.string.validation_password_required
                    f.authMethod == AuthMethod.PRIVATE_KEY && f.privateKey.isNotBlank() && !looksLikePrivateKey(f.privateKey) -> R.string.error_invalid_key
                    else -> null
                },
            )
        }

        /** Null leaves the stored secret alone (editing without re-entering it). */
        fun credentialsFor(f: ServerForm): ServerCredentials? = when (f.authMethod) {
            AuthMethod.PRIVATE_KEY -> if (f.privateKey.isBlank()) null
            else ServerCredentials(privateKey = f.privateKey, passphrase = f.passphrase.ifEmpty { null })
            AuthMethod.PASSWORD -> if (f.password.isEmpty()) null else ServerCredentials(password = f.password)
        }
    }
}
