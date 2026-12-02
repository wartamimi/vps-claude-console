package com.vpsclaude.console.remote.server

import com.vpsclaude.console.remote.testing.TestSshServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

class ServerProbeTest {
    @Test fun `detects claude in ~-local-bin and its flags`() = runBlocking {
        // Discovery prefers a claude on the login PATH; this machine may have one, which would win.
        org.junit.Assume.assumeTrue(ProcessBuilder("bash", "-lc", "command -v claude").start().waitFor() != 0)
        TestSshServer().use { server ->
            val bin = Files.createDirectories(server.home.resolve(".local/bin")).resolve("claude")
            Files.writeString(bin, "#!/bin/sh\ncase \"$1\" in --version) echo '2.1.0 (Claude Code)';; --help) echo '--output-format stream-json --include-partial-messages';; esac\n")
            Files.setPosixFilePermissions(bin, PosixFilePermissions.fromString("rwx------"))
            server.connect().use { conn ->
                val caps = ServerProbe(conn).capabilities()
                assertTrue(caps.claude.installed)
                assertEquals(bin.toString(), caps.claude.path)
                assertEquals("2.1.0 (Claude Code)", caps.claude.version)
                assertTrue(caps.claude.supportsPartialMessages)
                assertEquals(server.home.toString(), caps.homeDirectory)
                assertEquals(ProcessBuilder("sh", "-c", "command -v tmux").start().waitFor() == 0, caps.tmux.installed)
            }
        }
    }

    @Test fun `an explicit claude path override wins`() = runBlocking {
        TestSshServer().use { server ->
            val bin = Files.createDirectories(server.home.resolve("tools")).resolve("claude")
            Files.writeString(bin, "#!/bin/sh\necho '9.9.9 (Claude Code)'\n")
            Files.setPosixFilePermissions(bin, PosixFilePermissions.fromString("rwx------"))
            server.connect().use { conn ->
                val caps = ServerProbe(conn).capabilities(claudeOverride = bin.toString())
                assertEquals(bin.toString(), caps.claude.path)
                assertEquals("9.9.9 (Claude Code)", caps.claude.version)
                assertFalse(caps.claude.supportsPartialMessages)
            }
        }
    }

    @Test fun `reports a missing claude install`() = runBlocking {
        TestSshServer().use { server ->
            server.connect().use { conn ->
                val caps = ServerProbe(conn).capabilities(claudeOverride = "/nonexistent/claude")
                // Only fails if a real claude happens to be installed on this machine.
                if (ProcessBuilder("sh", "-c", "command -v claude").start().waitFor() != 0) assertFalse(caps.claude.installed)
            }
        }
    }

    @Test fun `reads live stats from proc`() = runBlocking {
        TestSshServer().use { server ->
            server.connect().use { conn ->
                val stats = ServerProbe(conn).stats()
                assertNotNull(stats)
                assertTrue(stats!!.memTotalBytes > 0)
                assertTrue(stats.diskTotalBytes > 0)
            }
        }
    }
}
