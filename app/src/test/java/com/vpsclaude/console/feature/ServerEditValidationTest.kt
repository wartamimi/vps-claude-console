package com.vpsclaude.console.feature

import com.vpsclaude.console.R
import com.vpsclaude.console.domain.model.AuthMethod
import com.vpsclaude.console.feature.servers.ServerEditViewModel
import com.vpsclaude.console.feature.servers.ServerForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerEditValidationTest {
    private val key = "-----BEGIN OPENSSH PRIVATE KEY-----\nabc\n-----END OPENSSH PRIVATE KEY-----\n"
    private val valid = ServerForm(name = "VPS", host = "203.0.113.7", port = "22", username = "ubuntu", privateKey = key)

    @Test fun `a complete form is valid`() = assertTrue(ServerEditViewModel.validate(valid, hasStoredSecret = false).isEmpty)

    @Test fun `bad port, host and user are rejected`() {
        val e = ServerEditViewModel.validate(valid.copy(port = "70000", host = "bad host!", username = "a b"), false)
        assertEquals(R.string.validation_port, e.port)
        assertEquals(R.string.validation_host, e.host)
        assertEquals(R.string.validation_username, e.username)
    }

    @Test fun `ipv6 and dns names are accepted`() {
        assertNull(ServerEditViewModel.validate(valid.copy(host = "2001:db8::1"), false).host)
        assertNull(ServerEditViewModel.validate(valid.copy(host = "vps.example.com"), false).host)
    }

    @Test fun `a new server needs a secret, an edited one may keep the stored secret`() {
        val noKey = valid.copy(privateKey = "")
        assertEquals(R.string.validation_key_required, ServerEditViewModel.validate(noKey, false).secret)
        assertNull(ServerEditViewModel.validate(noKey, true).secret)
        assertEquals(R.string.validation_password_required, ServerEditViewModel.validate(noKey.copy(authMethod = AuthMethod.PASSWORD), false).secret)
    }

    @Test fun `text that is not a private key is rejected`() {
        assertEquals(R.string.error_invalid_key, ServerEditViewModel.validate(valid.copy(privateKey = "ssh-ed25519 AAAA pub"), false).secret)
    }

    @Test fun `empty secrets leave stored credentials untouched`() {
        assertNull(ServerEditViewModel.credentialsFor(valid.copy(privateKey = "")))
        assertNull(ServerEditViewModel.credentialsFor(valid.copy(authMethod = AuthMethod.PASSWORD, password = "")))
        val c = ServerEditViewModel.credentialsFor(valid.copy(passphrase = "pp"))!!
        assertEquals("pp", c.passphrase)
        assertNull(c.password)
    }

    @Test fun `credentials never print their secrets`() {
        val c = ServerEditViewModel.credentialsFor(valid.copy(passphrase = "hunter2"))!!
        assertTrue("hunter2" !in c.toString() && "OPENSSH" !in c.toString())
    }
}
