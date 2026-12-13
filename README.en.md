## 2.0.0-beta14 guide

- Choose Morse (default), Matrix or Eclipse under Settings → Appearance → Launcher icon. Your launcher may take a few seconds to refresh.
- New server agents created on mobile use the default skill directories with all listed skills and toolsets initially enabled, including shell and file writes. Edit per agent, save and start a fresh chat. Requires Linux, no_skills, skills.external_dirs and profile-scoped /api/config. Credential sharing is selected by default and requires confirmation. Hermes then copies launch environment settings including model, tool and potentially other service keys on the server and shares logins. Copied keys do not rotate automatically. Turning this off skips the copy but server login policies still apply. Sessions are not copied. Server permissions still apply.
- Long-press a project and select Remove to hide it on this device. Restore it from Removed. The server workspace, files and sessions stay intact.
- **In-app artifact preview** — Result cards in chat offer **Preview** next to Download: Markdown, plain text, code (monospace, no highlighting), images (pinch-zoom), PDF (page-by-page), csv/tsv (table view with a sticky header, up to 1000 rows × 50 columns), xlsx and legacy xls (sheet tabs, cached formula values, format-based date detection, up to 20 sheets and 500 rows × 60 columns per sheet), docx and legacy doc (headings, lists and tables; images appear as placeholders), pptx and legacy ppt (swipe between slides; title and body text only). Pseudo .xls exports from legacy government systems (HTML tables or SpreadsheetML 2003 XML) are detected automatically. Text formats read the first 512 KB and show a truncation notice; images and Office files cap at 20 MB, PDF at 50 MB. Oversized, corrupted, encrypted (FILEPASS/fEncrypted) or unsupported files show a clear notice and fall back to download. Not previewable: odt/ods/odp and audio/video; xls parsing targets BIFF8 (Excel 97-2003) with best-effort BIFF5/7; doc extraction covers body and table text only (no headers/footers, footnotes or tracked changes). Text encoding detection covers UTF-8 and GBK. Everything is parsed on-device by a built-in lightweight OLE2/BIFF/Word/PPT parser — no third-party office libraries, no extra service.
- **Protected-file approvals** — Write requests to server-protected files (such as SOUL.md and AGENTS.md) require approval on your phone every time. The current version offers Allow once / Allow for session / Deny only; there is no "always allow". The protected scope is decided by the server.
- Edit the display name, description, SOUL.md, avatar, default model and CLI toolsets on a server supporting profiles.list, profiles.describe, profiles.configure and profile assets. Choose a preset or a local image up to 15 MB. Images are cropped to a 256 px square and uploaded on save. Changes can apply separately. Reopen the profile after a partial failure.
- **Hermes server** — Open 智能体 and configure your Dashboard URL, login and workspace. With a profile-aware Hermes server you can list, create and switch profiles. Enter role instructions during creation and configure credentials and models on the server. Sessions, projects and skills follow the selected profile. Older servers can use the default chat.
- **Direct API** — Choose 智能体 → API 直连. Enter an HTTPS base URL such as `https://api.example.com/v1`, model ID and separate API key. Use a provider that allows third-party OpenAI-compatible streaming Chat Completions clients with Bearer authentication. Your provider bills your token plan or metered usage.
- Direct mode supports text chat. The current conversation and key are encrypted on the device. Each request sends your question and completed turns to the selected endpoint. Choose 另存到手机 under a reply to export Markdown. Clearing the chat removes its history. Removing the configuration also removes the key.
- Debug builds use the `.preview` suffix and install alongside production.
- Since 2.0 the session working directory comes from the selected **project**: browse a server directory when creating or editing a project and set it as primary; new chats start there. With no project selected the server assigns its default directory. Settings no longer has a hand-typed non-project directory field.
- The server guide below dates from 1.0.1 and has been updated for 2.0; the 1.0.1 signing and upgrade notes are kept under Upgrading & signing.

---

<div align="center">

<img src="docs/assets/hero.png" alt="Hermes Android client screenshots" width="860">

# Hermes Android Client

**Your own Hermes Agent, in your pocket.**

Continue conversations per project · move files in and out of the workspace · switch server-side models · run installed skills

[![Release](https://img.shields.io/github/v/release/jack3344wong/hermes-android-client?label=release&color=071D4F)](https://github.com/jack3344wong/hermes-android-client/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](#install--first-connection)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](#build-from-source)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](#build-from-source)
[![License](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[简体中文](README.md) · [**English**](README.en.md)

[Download APK](https://github.com/jack3344wong/hermes-android-client/releases/latest) · [Quick start](#install--first-connection) · [Features](#features) · [Build](#build-from-source)

</div>

---

## What is this

A **standalone Android client** for the [Hermes Agent](https://github.com/NousResearch/hermes-agent) **you host yourself**. The UI is Chinese; light / dark mode, three colour schemes and four message font sizes are built in.

The app ships with **no preset server, account or key**. A fresh install is a blank slate: you fill in the service URLs, credentials, workspace directory and optional LAN address yourself. Credentials are stored encrypted on the device with the Android Keystore and are never sent to a third party.

> An OpenAI-compatible endpoint alone is not enough. Chat runs over the Dashboard WebSocket, so you need a Hermes Dashboard you can log in to (see [Server requirements](#server-requirements)).

## Features

| | Feature | Details |
| --- | --- | --- |
| 💬 | **Streaming chat** | Live output, stop at any time; after a dropped socket, "refresh session" pulls the reply the server already finished |
| 📊 | **Native Markdown** | Tables, headings, emphasis, lists, quotes, code blocks and links; wide tables and long code lines scroll horizontally inside the message |
| 🗂️ | **Projects & sessions** | Start or continue a conversation per project; switching projects refreshes history; the session list shows message counts and model |
| 📁 | **File transfer** | Browse the workspace, upload and download files (100 MiB per file), reference a file directly in chat |
| 👁️ | **Artifact preview** | Preview Markdown, text, code, images, PDF and csv/tsv/xlsx/xls/docx/doc/pptx/ppt (incl. Office 97-2003 binaries and pseudo .xls) right from the result card, all parsed on-device; unsupported formats fall back to download |
| 🧠 | **Models & reasoning effort** | The picker refreshes the catalogue on open, searchable by model or provider; switching changes server-side config |
| 🧩 | **Skills** | Browse skills installed on the server, invoke them by typing `/` |
| 🤖 | **Agents & profiles** | List, create and switch server profiles; edit display name, description, role instructions, avatar, default model and toolsets; an interrupted creation can be verified and completed without creating it twice |
| 🌿 | **Project Git** | Branch, pending changes and per-file diffs; on confirmation the server commits all pending changes (no push) |
| 🗑️ | **Remove & restore projects** | Long-press removes a project from this device only; restore it from Removed. Server workspace, files and session history stay intact |
| 🎨 | **Appearance** | Light / dark / follow system, Hermes / GitHub / Solarized palettes, four font sizes, persisted across restarts |
| 🔐 | **Credential safety** | EncryptedSharedPreferences storage, write-then-read-back verification, no pre-filled old password |

## Screenshots

<table>
  <tr>
    <td width="33%" align="center"><img src="docs/assets/chat-light.png" width="260"><br><sub>Markdown table · light</sub></td>
    <td width="33%" align="center"><img src="docs/assets/chat-dark.png" width="260"><br><sub>Same session · dark</sub></td>
    <td width="33%" align="center"><img src="docs/assets/drawer.png" width="260"><br><sub>Projects & recent sessions</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/assets/files.png" width="260"><br><sub>Workspace file transfer</sub></td>
    <td width="33%" align="center"><img src="docs/assets/models.png" width="260"><br><sub>Models & reasoning effort</sub></td>
    <td width="33%" align="center"><img src="docs/assets/skills.png" width="260"><br><sub>Server skill catalogue</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/assets/settings-appearance.png" width="260"><br><sub>Appearance & connection mode</sub></td>
    <td width="33%" align="center"><img src="docs/assets/settings-connection.png" width="260"><br><sub>Connection & credentials</sub></td>
    <td width="33%" align="center"><sub>Captured on an Android 14 emulator<br>against demo data.<br>No real account is shown.</sub></td>
  </tr>
</table>

## Install & first connection

1. **Requirements**: Android 8.0 (API 26) or newer. Download `HermesClient-<version>.apk` and `SHA256SUMS` from [Releases](https://github.com/jack3344wong/hermes-android-client/releases/latest), verify, then install:

   ```sh
   sha256sum -c SHA256SUMS
   ```

2. **Prepare the server**: the verified baseline is **Hermes Agent v0.22.5**. Configure a working model first, and prepare an **existing absolute directory** the service account can read and write as a project workspace (a dedicated subdirectory per project is recommended). With no project selected the server assigns its default directory; there is no session directory to type in.

3. **Enable Dashboard login**: inside a trusted LAN or your own VPN, enable remote authentication with the built-in **basic username/password**. Give the phone a trusted **HTTPS** entry point; the proxy must forward cookies and the WebSocket upgrade and allow `/api/ws`. The file directory must satisfy both filesystem permissions and the Dashboard file-access scope. OAuth-only, OIDC-only or local no-login modes cannot be used by this version's login flow. [Upstream Dashboard configuration](https://github.com/NousResearch/hermes-agent/blob/v0.22.5/website/docs/user-guide/features/web-dashboard.md)

4. **Optional: API connection test**. Enable `API_SERVER_ENABLED=true` on the server, generate your own `API_SERVER_KEY`, start or restart `hermes gateway` and expose it over HTTPS. Provider API keys or subscription credentials stay on the Hermes server. [Upstream API Server configuration](https://github.com/NousResearch/hermes-agent/blob/v0.22.5/website/docs/user-guide/features/api-server.md)

5. **Fill in the settings**:

   | Setting | Example | Notes |
   | --- | --- | --- |
   | Server URL (with `/v1`) | `https://api.example.org/v1` | Used by "test connection" only |
   | API key | your `API_SERVER_KEY` | Stored encrypted on the device |
   | Dashboard HTTPS URL | `https://dashboard.example.org` | Chat, projects and files all use this |
   | Dashboard username / password | the account created when enabling the Dashboard | An empty password field keeps the stored one |
   | Project workspace directory | `/srv/hermes/notes` | Chosen under Projects -> New/Edit -> browse server directories, not typed in Settings |
   | Connection mode | System / VPN or LAN | LAN mode resolves the hostname to the IP you enter; TLS still validates the original hostname |

   Both services may share one hostname; enter the ports your deployment uses. When using a WireGuard-style tunnel, connect the tunnel on the phone first. If the two entry points live on different hosts, leave the IP empty and let the system resolve each one.

6. **Save → test connection → log in to the Dashboard**, then start a new session and send a short message. A successful API test only proves the model-list endpoint is reachable; real chat also needs the Dashboard login and the WebSocket. To pin a working directory, create or select a project first.

## Server requirements

| Capability | Contract used by the client |
| --- | --- |
| API connection test | Bearer-authenticated `GET /v1/models`. The source also contains a `/v1/chat/completions` SSE implementation; the 1.0.x chat UI uses the WebSocket below. |
| Login & chat | `POST /auth/password-login` (`provider=basic` in JSON), session cookie, `POST /api/auth/ws-ticket`, `WSS /api/ws`. JSON-RPC uses `session.create`, `session.resume`, `prompt.submit` and consumes streaming events. |
| Projects & sessions | `GET /api/chat/workspaces`; `projects.create/get/update/add_folder/remove_folder/set_primary/delete`. `GET /api/sessions`, single-session detail and messages; deletion first fetches a mutation-snapshot and submits the version plus a request id. |
| Files | `GET /api/files?path=…`, multipart `POST /api/files/upload-stream`, `GET /api/files/download`. 100 MiB per uploaded file. |
| Models | `GET /api/model/options?refresh=true`, `/api/model/info`, `/api/config`, `POST /api/model/set`. Switching models changes server-side configuration. |
| Skills | `GET /api/skills` lists installed skills. `commands.catalog` marks invocable skills, `command.dispatch` runs the selected command. |
| Agent profiles | `profiles.list`, `profiles.describe`, `profiles.configure`, `profiles.get_asset`, `profiles.set_asset`; creation uses `POST /api/profiles` (`no_skills`, `mirror_credentials`, `share_auth`). |
| Project Git | `/api/git/worktrees`, `/api/git/status`, `/api/git/review/list`, `/api/git/file-diff`, `/api/git/review/diff`, `/api/git/review/stage`, `/api/git/review/commit` (`push=false`). |
| Approval / clarify | Standard `approval.request` / `clarify.request` events (not request frames) delivered over the WS event stream; answered with `approval.respond` / `clarify.respond` RPCs. |

**Verification scope**: against an isolated checkout of upstream v0.22.5 (`bf0203a`) with a temporary account, the client protocol was exercised end to end for basic login, cookies, ticket minting, WebSocket, skill catalogue, project creation, session creation with an explicit cwd, session listing, file listing and byte-identical upload/download, model info and catalogue refresh; 107 related upstream tests passed. The tests used an initialised session database — on a fresh, uninitialised environment the session list once returned 503. The minimum compatible older version, real model invocation and the phone end-to-end experience are not yet verified.

## Build from source

Requires JDK 17, Android SDK Command-line Tools, Platform 34 and Build Tools 34.0.0. Point `ANDROID_HOME` at your SDK, or write `local.properties` in the repository root:

```properties
sdk.dir=/path/to/Android/Sdk
```

```sh
sdkmanager "platforms;android-34" "build-tools;34.0.0"
./gradlew --version
./gradlew --no-build-cache :app:assembleDebug :app:assembleRelease :app:lintRelease
```

The wrapper pins Gradle 8.9 and verifies the distribution SHA-256. AGP 8.5.2, Kotlin 2.0.21, application id `com.personalhub.hermesclient`; the current source is versionName 2.0.0-beta14, versionCode 49, while the published release is still 1.0.1 / versionCode 26. The first build needs access to the Gradle distribution site and the Maven repositories declared in the build (including the Aliyun public mirror). On Windows use `gradlew.bat`.

- Debug build: `app/build/outputs/apk/debug/app-debug.apk`, signed with your local debug certificate.
- Release build: `app/build/outputs/apk/release/app-release-unsigned.apk`, must be signed before it can be installed.

Two independent builds from a clean checkout produce byte-identical unsigned APKs; the hash changes once a signing certificate is applied.

## Known limitations

- **Approval and clarify**: approval.request / clarify.request travel as standard gateway WebSocket events (``PendingControls.publish()``, not server->client request frames); the client needs no ``client.capabilities`` advertisement. The cards and ``approval.respond`` / ``clarify.respond`` RPCs are fully operational without a capability flag. Only older clients relayed through ``OldPromptWire`` get them translated to request frames.
- **Model switching is global**: `POST /api/model/set` writes the server configuration and affects new sessions on every surface; it is not a per-conversation setting.
- **Phone end-to-end is unverified**: first install, real-account chat and the uninstall/reinstall upgrade path still need a physical device; 2.0 overwrite installs have only been verified on an Android 14 emulator.
- Launcher icons now ship a monochrome layer (Android 13+ themed icons); three icons can be switched under Settings -> Appearance.

## Privacy & security

- No bundled server address, account, key or telemetry.
- Credentials live in `EncryptedSharedPreferences` (Android Keystore, AES256). Every save is read back and compared; a mismatch prompts a retry instead of logging in with an unconfirmed value.
- The password field opens empty; leaving it empty keeps the stored password. A blank username or password is rejected in the UI instead of being sent to the server.
- Logins are single-flight with a short backoff (15 s after 401, 65 s after 429) so concurrent retries cannot trip the server's rate limit.
- `allowBackup=false`; login requests do not follow redirects and a 3xx answers with a "use the final URL" message.

## Upgrading & signing

Android decides whether an install can overwrite an existing app by application id and signing identity. This release keeps the id `com.personalhub.hermesclient` but uses a different certificate from the old debug builds: **uninstall the old debug build first**. Uninstalling clears the connection settings, encrypted credentials and appearance stored on the phone; sessions, projects and files on the server are untouched and available again after logging in. To keep both installed side by side you would have to build with a different application id.

The 2.0 `.preview` debug build and personal test builds use your local debug certificate, which differs from the 1.0.1 release certificate, so those cannot overwrite each other either and need an uninstall first. 2.0 test builds sharing one debug certificate and an increasing versionCode do overwrite in place, keeping local settings and encrypted credentials.

The signing certificate fingerprint of the release asset is recorded in [RELEASE-v1.0.1.md](RELEASE-v1.0.1.md); verify it yourself with `apksigner verify --print-certs`. Later releases keep the same signature.

## License

The project's own code and artwork are released under [MIT](LICENSE). Third-party components shipped with the app are listed in [licenses/SOURCES.md](licenses/SOURCES.md) and [licenses/DEPENDENCIES.md](licenses/DEPENDENCIES.md). The launcher icon was designed for this project from the classical messenger motif and contains no third-party organisation or brand mark.

This is an independent client and is not affiliated with Nous Research.
