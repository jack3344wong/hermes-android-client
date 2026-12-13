<p align="right"><a href="README.md">Simplified Chinese</a> / English</p>

![Hermes for Android · Conversation and skills](docs/assets/hermes-en.png)

<p align="center"><a href="https://github.com/jack3344wong/hermes-android-client/releases/download/v2.0.0-beta14/HermesClient-2.0.0-beta14.apk"><strong>Get Beta 14 ↓</strong></a> · <a href="https://github.com/jack3344wong/hermes-android-client/releases/tag/v2.0.0-beta14">Notes</a> · <a href="https://github.com/jack3344wong/hermes-android-client/releases/tag/v1.0.1">Stable&nbsp;1.0.1</a></p>
<p align="center"><sub>Android 8.0+  /  8.34 MiB  /  <a href="https://github.com/jack3344wong/hermes-android-client/releases/download/v2.0.0-beta14/SHA256SUMS">SHA-256</a>  /  MIT</sub></p>

*Beta 14 uses a Chinese interface. This page uses English mockups and translated menu labels.*

Before leaving your desk, you ask Hermes to investigate a flaky test. On the train, you open the same project on your phone. Hermes has two ideas and a question. You reply, “Start with a test that reproduces the failure,” and watch the run continue.

**Hermes for Android** is an independent native client for [Hermes Agent](https://github.com/NousResearch/hermes-agent). Your server manages model access, runs the tools and holds the project files. Your phone lets you resume a session, respond to requests, review changes and open the results.

Only have an API key? Open **Agents → Direct API**, enter an HTTPS base URL, model ID and key, then tap **Save and chat**. Direct mode supports streaming text and Markdown export. The project features below require a Hermes server.

## Give each agent a role

Enable terminal access for a debugger and writing skills for a documentation agent. Each profile has its own instructions, avatar, default model and tool settings. Switching profiles also switches sessions, projects and skills.

<p align="center"><img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_03.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_06.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_07.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_08.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_09.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_10.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_11.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_18.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_19.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_20.png"></p>

Choose from 20 built-in avatars or upload a photo. If setup is interrupted, check the existing profile and fill in missing settings. In a conversation, search skills by name or description, or pick a recently used skill.

Credential sharing is selected by default and can copy model and tool credentials. Review sharing and tool permissions before creating a profile.

## Step in when Hermes needs you

Follow tool progress or stop a run. Approval requests appear above the composer. When Hermes needs clarification, choose an answer or type your own.

![Approval and clarification cards](docs/assets/decisions-en.png)

Your server determines which choices appear. It can require approval for every write to protected files such as `SOUL.md` and `AGENTS.md`. Reopen a session to recover the current run state.

## Review the diff before committing

Choose a directory on the server as your project workspace. New sessions start there. Try this review prompt:

> Check the uncommitted changes. Find one likely regression, name the file and trigger, and give me the shortest reproduction. Leave the code untouched.

Open **Git** in the conversation to inspect the branch, changed files and individual diffs. Return to the conversation to question a change. If the working tree changes during review, refresh and check it again before committing.

**Commit all changes** includes every pending change and new file in the repository. The commit stays on the current branch on the server. Nothing is pushed automatically.

## Open the result where it arrives

Preview a report or switch worksheets, then return to the same message. Download the original or reference a server file in your next prompt.

![English preview examples for Markdown, an Excel 97–2003 workbook and a Word document](docs/assets/previews-en.png)

- **Text and code** · Markdown tables, code blocks, UTF-8 and GBK. Text previews show the first 512 KB.
- **Spreadsheets and documents** · CSV, TSV, Excel, Word and PowerPoint, including legacy `.xls`, `.doc` and `.ppt`. Inspect cached formula results and swipe through slides.
- **Images and PDFs** · Pinch to zoom and load PDFs one page at a time. Preview limits are 20 MB for images and Office files and 50 MB for PDFs.

Some older systems export HTML tables or SpreadsheetML with an `.xls` extension. The client inspects the contents to recognize both. Files are parsed on your phone without a third-party conversion service. Download originals for encrypted files or complex layouts.

## Connect your Hermes server

1. Start with a working Hermes Agent. The phone needs a trusted HTTPS Dashboard endpoint with basic login and WebSocket support.
2. Open **Agents → Hermes server → Connection and appearance**. Enter your Dashboard URL, username and password. Save and sign in. Connect your VPN first if needed.
3. Choose an agent and resume a conversation, or create a project and select a server directory. Sessions outside a project use the server default.

[Server setup](docs/guide.en.md) · [Build from source](docs/guide.en.md#build-from-source) · [Privacy and security](docs/guide.en.md#privacy--security)

<details>
<summary>Implementation notes</summary>

- Native Kotlin and Jetpack Compose UI. Server mode gets a session ticket from the Dashboard and exchanges streaming events, approvals and questions over WebSocket.
- Direct mode uses OpenAI-compatible streaming Chat Completions. The key and current chat are encrypted on the phone. Your chosen endpoint receives prompts and context. Provider charges may apply.
- Kotlin readers handle OOXML and OLE2 on the device. Legacy readers parse BIFF8, reconstruct Word text from the piece table and extract slide text from PowerPoint.
- The signed 1.0.1 and Beta 14 releases share a certificate. In-place upgrade was verified on an Android 14 emulator. Downgrading usually requires uninstalling and clearing local data.

</details>

## What sent you back to your desk?

[Open an issue](https://github.com/jack3344wong/hermes-android-client/issues/new) with the task, the point where you got stuck and what you wanted to do on your phone. Include your Android version and connection mode for bugs. Redact accounts, addresses and keys.

[MIT license](LICENSE) · [Third-party notices](licenses/SOURCES.md) · Independent project, unaffiliated with Nous Research.
