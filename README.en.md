<p align="center"><a href="README.md">简体中文</a> · <b>English</b></p>

![Hermes Android · Away from your desk?](docs/assets/cover-en.svg)

<p align="center"><strong>Keep Hermes running on your server. Review changes, answer prompts and open the results on your phone.</strong></p>

<p align="center">
  <a href="https://github.com/jack3344wong/hermes-android-client/releases/download/v2.0.0-beta14/HermesClient-2.0.0-beta14.apk"><strong>↓ Download Android 2.0 Beta 14 · APK</strong></a>　·　
  <a href="https://github.com/jack3344wong/hermes-android-client/releases/tag/v2.0.0-beta14">Release notes</a>　·　
  <a href="https://github.com/jack3344wong/hermes-android-client/releases/download/v2.0.0-beta14/SHA256SUMS">SHA-256</a>　·　
  <a href="https://github.com/jack3344wong/hermes-android-client/releases/tag/v1.0.1">Stable 1.0.1</a>
</p>

<p align="center"><sub>Android 8.0+　·　8.34 MiB　·　Pre-release · Installs over the signed 1.0.1 release</sub></p>

## Try a code review

Open a Git project with uncommitted changes on your phone and ask Hermes:

> Review the current diff. Pick the change most likely to break something. Give me the filename, why it might fail and the shortest way to reproduce it. Leave the code untouched.

Tap **Git** in the conversation to check the diff file by file. Go back to ask a follow-up. When the server requests approval, you can allow or deny the action on your phone.

## Choose a connection

| If you have | Open Agents and choose | What you can do |
| --- | --- | --- |
| A self-hosted [Hermes Agent](https://github.com/NousResearch/hermes-agent) | **Hermes 服务器** · Enter your Dashboard HTTPS URL, username and password, then save and sign in | Switch profiles, use skills, resume projects, inspect Git diffs and transfer files |
| An OpenAI-compatible API key | **API 直连** · Enter an HTTPS base URL, model ID and key, then tap 保存并聊天 | Stream text replies and save Markdown without running Hermes |

Direct mode requires streaming Chat Completions. Your provider receives the prompt and conversation context and may charge for usage. Bring your own key. The interface is in Chinese.

[Dashboard, VPN and workspaces](docs/guide.en.md) · [Build from source](docs/guide.en.md#build-from-source) · [Privacy and signing](docs/guide.en.md#privacy--security)

## From conversation to files

<table>
<tr><td align="center" width="33%" valign="top"><strong>Compare options</strong><br><br><img src="docs/assets/chat-light.png" alt="Compare options" width="248"></td><td align="center" width="33%" valign="top"><strong>Browse skills</strong><br><br><img src="docs/assets/skills.png" alt="Browse skills" width="248"></td><td align="center" width="33%" valign="top"><strong>Open a workbook</strong><br><br><img src="docs/assets/workbook.png" alt="Open a workbook" width="225"></td></tr>
</table>

These emulator screenshots use sample data. Some show earlier versions. Preview code, Markdown, images, PDFs, CSV and Office files on the device, including legacy `.xls`, `.doc` and `.ppt`. Return to the same place in the conversation.

**Before you try it** · New server profiles can copy service keys through the default credential-sharing option. Review permissions and tools first. A Git commit includes all pending changes in the repository and stays on the server without pushing.

## What still sends you back to your desk?

[Open an issue](https://github.com/jack3344wong/hermes-android-client/issues/new) and tell us what you wanted to finish on your phone. For bugs, include your Android version, connection mode and steps to reproduce. Redact addresses, accounts and keys.

An independent Android client for [Hermes Agent](https://github.com/NousResearch/hermes-agent), unaffiliated with Nous Research. [MIT](LICENSE) · [Third-party notices](licenses/SOURCES.md)
