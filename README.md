# VPS Claude Console

A native Android app (Kotlin, Jetpack Compose, Material 3) for driving [Claude Code](https://docs.claude.com/en/docs/claude-code) on your own Ubuntu VPS over SSH.

The app connects with real SSH (SSHJ), runs Claude Code inside **tmux** on the server so work keeps going when your phone sleeps, and renders Claude's `stream-json` output as a chat with tool calls and permission cards. A terminal view mirrors the actual tmux pane for anything interactive. There is also an SFTP file manager and a local, searchable history.

> Status: the SSH, tmux, Claude runner, stream parser and SFTP engine are covered by automated tests against an embedded SSH server and a real tmux. The Android UI is built and unit-tested in CI. **It has not yet been tested end to end against a real VPS.** Please report what you find.

## Features

- **Servers**: add with private key (paste, import, or generate Ed25519 on the device) or password; test connection; live load, memory, disk and uptime read from `/proc` and `df`; run a one-off command; install tmux (with confirmation, passwordless sudo only).
- **Host key safety**: trust on first use with the SHA-256 fingerprint shown for you to compare. A changed key blocks the connection; there is no "accept anyway" button.
- **Sessions**: list tmux sessions, open them, end them (with confirmation), start a new Claude session from a folder picker with recent folders.
- **Chat**: streaming Markdown with code highlighting and copy, collapsible tool cards, **permission cards that are never auto-approved**, stop button, retry that refills the input (never resends on its own), reconnect banner.
- **Terminal mode**: tmux `capture-pane` mirror with quick keys (Enter, Esc, Ctrl+C, Y, N, Ctrl+D, Tab, arrows).
- **Files**: browse, show hidden, filter, preview text and Markdown, upload, download, new folder, rename, delete (with confirmation).
- **History**: searchable, rename, delete; survives restarts. A reply that was running when the app closed is picked up again. Chats also survive uninstalling the app: their turn files stay on the server, and the first connection after a reinstall rebuilds them (or tap **Restore chats from server** on the server screen). SSH keys are not part of this; add the server again first.
- **Settings**: dark, light or system theme, Material You colours, English and Bahasa Indonesia, code font size, timeouts, keep-alive, automatic reconnect, notifications when Claude finishes, trusted servers, wipe all credentials, clear history.
- Animated splash and a short first-run introduction; haptic feedback on key actions.
- Phone layout with a floating pill navigation bar; tablets and foldables get a navigation rail.

## Server setup (Ubuntu 22.04 / 24.04)

### 1. SSH access with a key

On the phone, open **Add server → Generate key**, then copy the public key. On the server, as the user the app will log in as:

```bash
mkdir -p ~/.ssh && chmod 700 ~/.ssh
echo 'ssh-ed25519 AAAA... vps-claude-console@phone' >> ~/.ssh/authorized_keys
chmod 600 ~/.ssh/authorized_keys
```

You can also paste or import an existing OpenSSH private key (Ed25519, ECDSA or RSA; passphrases are supported).

To compare the fingerprint the app shows on the first connection:

```bash
ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub
```

### 2. tmux

```bash
sudo apt update && sudo apt install -y tmux
```

### 3. Claude Code

```bash
curl -fsSL https://claude.ai/install.sh | bash
# or: npm install -g @anthropic-ai/claude-code
claude   # run once over SSH to sign in, then exit
```

The app looks for `claude` on the login `PATH` and in the usual places (`~/.local/bin`, `~/.claude/local`, `~/.npm-global/bin`, `/usr/local/bin`, nvm). If yours is elsewhere, set **Claude Code path** on the server.

### 4. Optional hardening

```bash
# /etc/ssh/sshd_config
PasswordAuthentication no
PermitRootLogin no
```

```bash
sudo systemctl reload ssh
```

## How it works

- Each chat is a tmux session named `vcc-<folder>-<random>`. Each prompt runs in its own tmux window as `claude -p --output-format stream-json --verbose`, with `--resume <session id>` for follow-ups.
- The prompt is written to a file in `~/.vps-claude-console/sessions/` (mode 600) over the SSH channel's stdin and piped to Claude. Nothing you type is spliced into a shell command; every remote argument is single-quoted.
- Output goes to a `.jsonl` file that the app tails. If the phone disconnects, the reply keeps being written and the app catches up from the file.
- When Claude Code needs permission, its result lists the denied tool calls. The app shows each as a card. **Approve** re-runs the next step with exactly that tool allowed (`--allowedTools "Bash(<that command>)"` or the tool name). `--dangerously-skip-permissions` is never used.
- **Stop** sends Ctrl+C to the window and then closes it.

## Security

- Private keys, passphrases and passwords are encrypted with AES-256-GCM using a key in the Android Keystore, stored in `noBackupFilesDir`. They are never shown again after saving and never logged; credential classes redact `toString()`.
- Backups and device transfer are disabled for app data. Cleartext traffic is disabled by Network Security Config.
- No credentials, API keys or demo servers are built in. The app does not talk to any service other than your server.
- Host keys are pinned per host and port. A mismatch blocks the connection until you remove the old key yourself under **Settings → Trusted servers**.
- Destructive actions (delete server, end session, delete file, wipe credentials, clear history, install tmux) all ask first.

## Building

Requirements: JDK 17+ (CI uses 21) and the Android SDK (compileSdk 36).

```bash
./gradlew :domain:test :remote:test      # engine tests, needs tmux installed locally
./gradlew :app:testDebugUnitTest          # ViewModel and parser tests
./gradlew :app:assembleDebug              # app/build/outputs/apk/debug/
```

GitHub Actions (`.github/workflows/build.yml`) runs all of the above plus lint on every push and uploads the debug APK as the `vps-claude-console-debug-apk` artifact.

Without the Android SDK you can still run the engine tests with `./gradlew -Pvcc.jvmOnly=true :domain:test :remote:test`.

### Project layout

| Module | What it holds |
| --- | --- |
| `domain` | Models and repository interfaces (pure Kotlin) |
| `remote` | SSH engine: connection, host-key verification, reconnection, tmux, Claude runner, stream-json parser, SFTP, ANSI parsing (pure Kotlin, tested with an embedded Apache MINA SSHD server) |
| `app` | Android app: Compose UI, Hilt, Room, DataStore, Keystore vault, WorkManager |

UI strings live in `scripts/strings_src.py`; run `python3 scripts/gen_strings.py` to regenerate the English and Indonesian `strings.xml`.

## Troubleshooting

| Message | What to check |
| --- | --- |
| Server rejected the username, key or password | The public key is in `~/.ssh/authorized_keys` of that user; `~/.ssh` is 700 and the file 600; the username is right. |
| Server identity changed | If you reinstalled the server, remove the old key in Trusted servers and verify the new fingerprint. Otherwise do not connect. |
| Server refused the connection | SSH port, firewall (`sudo ufw allow 22/tcp`), `systemctl status ssh`. |
| tmux is not installed | `sudo apt install -y tmux`. |
| Claude Code was not found | `which claude` in a login shell, or set the path on the server screen. |
| Claude does not support stream-json | Update Claude Code (`claude update`) or use terminal mode. |
| Reply stops with "Claude Code stopped before finishing" | Run `claude` manually over SSH once; it may need you to sign in again. |

## Known limitations

- Not yet tested end to end against a real VPS.
- Terminal mode polls `capture-pane` about three times a second; it is a mirror of the pane, not a full terminal emulator, so full-screen TUIs are readable but not pixel exact.
- Approving a permission continues the task in a new `--resume` step with that tool allowed, which is how Claude Code's non-interactive mode works; it is not an in-place "yes" to a running prompt. For that, use terminal mode with interactive `claude`.
- Installing tmux from the app needs passwordless sudo. The app never asks for or stores a sudo password.
- Only Ubuntu (and Debian-like) servers are targeted.

## Licences

Bundled fonts: Host Grotesk and JetBrains Mono under the SIL Open Font License 1.1 (texts in `app/src/main/assets/licenses`). Libraries are listed on the in-app About screen.
