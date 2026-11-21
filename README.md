<div align="center">

<img src="docs/assets/hero.png" alt="Hermes 安卓客户端界面预览" width="860">

# Hermes 安卓客户端

**把你自己服务器上的 Hermes Agent 装进口袋。**

按项目继续会话 · 收发工作目录里的文件 · 切换服务端模型 · 调用已安装技能

[![Release](https://img.shields.io/github/v/release/jack3344wong/hermes-android-client?label=release&color=071D4F)](https://github.com/jack3344wong/hermes-android-client/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](#安装与首次连接)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](#从源码构建)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](#从源码构建)
[![License](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[**简体中文**](README.md) · [English](README.en.md)

[下载 APK](https://github.com/jack3344wong/hermes-android-client/releases/latest) · [快速开始](#安装与首次连接) · [功能一览](#功能一览) · [从源码构建](#从源码构建)

</div>

---

## 这是什么

一个**独立的安卓客户端**，连接**你自己部署的** [Hermes Agent](https://github.com/NousResearch/hermes-agent)。界面为中文，支持浅色 / 深色、三套配色和消息字号。

应用里**没有任何预置服务器、账号或密钥**：装上之后是一张白纸，服务地址、账户、工作目录、局域网解析地址都由你在设置里填写。凭据用 Android Keystore 加密保存在本机，不会发往第三方。

> 只有 OpenAI 兼容接口不够。聊天走 Dashboard 的 WebSocket，需要一个能登录的 Hermes Dashboard（见[服务端要求](#服务端要求)）。

## 功能一览

| | 功能 | 说明 |
| --- | --- | --- |
| 💬 | **流式聊天** | 实时输出，可随时停止；断连后一键「刷新会话」取回服务器已完成的回复 |
| 📊 | **原生 Markdown** | 表格、标题、强调、列表、引用、代码块、链接；宽表格与长代码行可在消息内左右滑动 |
| 🗂️ | **项目与会话** | 按项目发起或继续对话，切换项目即时更新历史；会话列表带条数与模型 |
| 📁 | **文件收发** | 浏览工作目录、上传下载文件（单个上限 100 MiB），可把文件直接引用进聊天 |
| 🧠 | **模型与思考强度** | 打开选择器即刷新目录，按模型或提供商搜索；切换影响服务端配置 |
| 🧩 | **技能** | 查看服务端已安装技能，输入 `/` 直接调用 |
| 🎨 | **外观** | 浅色 / 深色 / 跟随系统，Hermes / GitHub / Solarized 三套配色，四档消息字号，重启保持 |
| 🔐 | **凭据安全** | EncryptedSharedPreferences 加密存储；写入后读回校验；密码框不预填旧值 |

## 界面预览

<table>
  <tr>
    <td width="33%" align="center"><img src="docs/assets/chat-light.png" width="260"><br><sub>Markdown 表格 · 浅色</sub></td>
    <td width="33%" align="center"><img src="docs/assets/chat-dark.png" width="260"><br><sub>同一会话 · 深色</sub></td>
    <td width="33%" align="center"><img src="docs/assets/drawer.png" width="260"><br><sub>项目与最近会话</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/assets/files.png" width="260"><br><sub>工作目录文件收发</sub></td>
    <td width="33%" align="center"><img src="docs/assets/models.png" width="260"><br><sub>模型与思考强度</sub></td>
    <td width="33%" align="center"><img src="docs/assets/skills.png" width="260"><br><sub>服务端技能目录</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/assets/settings-appearance.png" width="260"><br><sub>外观与连接方式</sub></td>
    <td width="33%" align="center"><img src="docs/assets/settings-connection.png" width="260"><br><sub>连接与凭据</sub></td>
    <td width="33%" align="center"><sub>截图取自 Android 14 模拟器，<br>服务端为演示数据，<br>不含任何真实账户。</sub></td>
  </tr>
</table>

## 安装与首次连接

1. **系统要求**：Android 8.0（API 26）及以上。在 [Releases](https://github.com/jack3344wong/hermes-android-client/releases/latest) 下载 `HermesClient-<版本>.apk` 与 `SHA256SUMS`，先校验再安装：

   ```sh
   sha256sum -c SHA256SUMS
   ```

2. **准备服务端**：已核对的版本为 **Hermes Agent v0.22.5**。先在服务端配置能工作的模型，并准备一个服务账户可读写的**已有绝对目录**作为非项目会话目录（建议用单独的子目录）。

3. **开启 Dashboard 登录**：在可信局域网或自己的 VPN 内启用远程认证与内置 **basic 用户名/密码**。为手机提供受信任的 **HTTPS** 入口，代理须转发 Cookie 与 WebSocket Upgrade，并允许访问 `/api/ws`。文件目录须同时满足服务系统权限与 Dashboard 文件访问范围。仅启用 OAuth、OIDC 或本机免登录模式无法使用此版本的登录流程。[上游 Dashboard 配置](https://github.com/NousResearch/hermes-agent/blob/v0.22.5/website/docs/user-guide/features/web-dashboard.md)

4. **可选：API 连接测试**。在服务端启用 `API_SERVER_ENABLED=true`，自行生成 `API_SERVER_KEY`，启动或重启 `hermes gateway` 并提供 HTTPS 入口。供应商的 API key 或订阅凭据留在 Hermes 服务端。[上游 API Server 配置](https://github.com/NousResearch/hermes-agent/blob/v0.22.5/website/docs/user-guide/features/api-server.md)

5. **填写设置**：

   | 设置项 | 示例 | 说明 |
   | --- | --- | --- |
   | 服务器地址（含 `/v1`） | `https://api.example.org/v1` | 仅用于「测试连接」 |
   | API 密钥 | 你的 `API_SERVER_KEY` | 本机加密保存 |
   | Dashboard HTTPS 地址 | `https://dashboard.example.org` | 聊天、项目、文件都走这里 |
   | Dashboard 用户名 / 密码 | 启用 Dashboard 时设置的账户 | 密码留空表示沿用已保存值 |
   | 非项目会话目录 | `/srv/hermes/notes` | 服务端已有的绝对路径 |
   | 连接方式 | 系统 / VPN 或局域网 | 局域网模式把域名解析到你填的内网 IP，TLS 仍校验原域名 |

   两个服务可以共用一个域名，端口按部署填写。使用 WireGuard 等隧道时先在手机上连好自己的隧道；两个入口分属不同主机时把 IP 留空，让系统分别解析。

6. **保存 → 测试连接 → 登录 Dashboard**，回到聊天页新建会话发一条短消息。API 测试成功只说明模型列表入口可达；实际聊天还需要 Dashboard 登录、工作目录和 WebSocket。

## 服务端要求

| 功能 | 客户端使用的契约 |
| --- | --- |
| API 连接测试 | Bearer 鉴权的 `GET /v1/models`。源码还包含 `/v1/chat/completions` SSE 实现，1.0.x 聊天界面使用下述 WebSocket。 |
| 登录与聊天 | `POST /auth/password-login`（JSON 中 `provider=basic`），会话 Cookie，`POST /api/auth/ws-ticket`，`WSS /api/ws`。JSON-RPC 使用 `session.create`、`session.resume`、`prompt.submit`，消费流式事件。 |
| 项目与会话 | `GET /api/chat/workspaces`；`projects.create/get/update/add_folder/remove_folder/set_primary/delete`。`GET /api/sessions`、单会话详情与 messages；删除先取 mutation-snapshot，随请求提交版本及请求标识。 |
| 文件 | `GET /api/files?path=…`，multipart `POST /api/files/upload-stream`，`GET /api/files/download`。每个上传文件最多 100 MiB。 |
| 模型 | `GET /api/model/options?refresh=true`、`/api/model/info`、`/api/config`，`POST /api/model/set`。模型切换影响服务端配置。 |
| 技能 | `GET /api/skills` 展示已安装项。`commands.catalog` 区分可调用技能，`command.dispatch` 分发所选命令。 |

**验证范围**：在上游 v0.22.5（`bf0203a`）源码隔离环境中，以临时账户按客户端协议验证了 basic 登录、Cookie、取票、WebSocket、技能目录、项目创建、带指定 cwd 的会话创建、会话列表、文件列表与上传下载内容一致、模型信息及目录刷新，相关上游测试 107 项通过。测试使用初始化过的会话数据库；空环境尚未初始化时，会话列表曾返回 503。更早版本的最低兼容界限、真实模型调用与手机端到端体验尚未验证。

## 从源码构建

需要 JDK 17、Android SDK Command-line Tools、Platform 34 和 Build Tools 34.0.0。将 `ANDROID_HOME` 指向自己的 SDK 目录，或在仓库根目录写 `local.properties`：

```properties
sdk.dir=/path/to/Android/Sdk
```

```sh
sdkmanager "platforms;android-34" "build-tools;34.0.0"
./gradlew --version
./gradlew --no-build-cache :app:assembleDebug :app:assembleRelease :app:lintRelease
```

Wrapper 固定 Gradle 8.9 并校验分发包 SHA-256。AGP 8.5.2、Kotlin 2.0.21，包名 `com.personalhub.hermesclient`，versionName 1.0.1，versionCode 26。首次构建需要访问 Gradle 分发站点与配置中的 Maven 仓库（含阿里云公共镜像）。Windows 使用 `gradlew.bat`。

- 调试包：`app/build/outputs/apk/debug/app-debug.apk`，使用开发者本机调试证书。
- 正式包：`app/build/outputs/apk/release/app-release-unsigned.apk`，需签名后方可安装。

干净检出的两次独立构建产出逐字节一致的未签名 APK；签名后哈希随证书变化。

## 隐私与安全

- 不内置任何服务器地址、账号、密钥或统计上报。
- 凭据存于 `EncryptedSharedPreferences`（Android Keystore，AES256）；保存后逐项读回校验，读回不一致会提示重试，而不是拿未确认的值登录。
- 密码框打开时为空，留空沿用已保存值；用户名或密码为空时在前端拦下，不向服务器发送空字符串。
- 登录请求单飞 + 失败退避（401 等 15 秒、429 等 65 秒），避免并发重试触发服务端限流。
- `allowBackup=false`；登录请求不跟随重定向，遇 3xx 会提示填写最终地址。

## 升级与签名

Android 以应用 ID 和签名身份判断能否覆盖安装。本版沿用包名 `com.personalhub.hermesclient`，但与旧调试包证书不同：**旧调试版需要先卸载再安装**。卸载会清除手机上的连接设置、加密凭据与外观设置；服务器上的会话、项目和文件不受影响，重新登录即可继续。若要与旧版并存，只能改用不同的应用 ID 自行构建。

Release 附件的签名证书指纹记录在 [RELEASE-v1.0.1.md](RELEASE-v1.0.1.md)，可用 `apksigner verify --print-certs` 自行核对。后续版本延续同一签名。

## 许可

本项目自身代码与素材以 [MIT](LICENSE) 发布。随包分发的第三方组件许可与素材来源见 [licenses/SOURCES.md](licenses/SOURCES.md) 与 [licenses/DEPENDENCIES.md](licenses/DEPENDENCIES.md)。启动图标为本项目自行设计，题材取自古典神话中的信使形象，不含任何第三方机构或品牌的标志。

本项目是独立客户端，与 Nous Research 无隶属关系。