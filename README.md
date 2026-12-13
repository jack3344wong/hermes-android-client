## 2.0.0-beta14 使用说明

- 在「设置 → 外观 → 桌面图标」中点选信使（默认）、点羽或日蚀。桌面刷新可能需要几秒。
- 手机新建的服务器智能体共享默认档案的技能目录，初始开启全部可见技能和工具集（含终端和文件写入）。在「智能体 → 编辑 → 它能使用什么」搜索并调整，点完成后保存，新会话生效。需要支持 no_skills、skills.external_dirs 和按档案读写 /api/config 的 Linux 服务器。默认勾选共享凭据，可在创建前关闭。确认后 Hermes 在服务器复制启动档案的环境配置（可能含模型、工具和其他服务密钥），并共享账号登录。密钥副本不会自动同步。关闭复制仍受服务器共享登录策略影响。会话不复制。
- 长按项目 → 移除项目 → 仅从本机移除。可在「已移除」中恢复。服务器工作区、文件与历史会话均保留。
- **产物应用内预览**　对话里的产物结果卡提供「预览」与「下载」：支持 Markdown、纯文本、代码（等宽，无语法高亮）、图片（双指缩放）、PDF（逐页渲染）、csv/tsv（表格视图，首行固定，最多 1000 行 × 50 列）、xlsx 与旧版 xls（多工作表切换，公式显示缓存值，日期按格式识别，最多 20 个工作表、单表 500 行 × 60 列）、docx 与旧版 doc（标题/列表/表格，图片显示占位符）、pptx 与旧版 ppt（左右滑动翻页，仅标题与正文文本）。政务老系统导出的伪 .xls（HTML 表格或 SpreadsheetML 2003 XML）自动识别。文本类只读取前 512 KB 并提示截断；图片与 Office 文件上限 20 MB，PDF 上限 50 MB；超限、损坏或加密（FILEPASS/fEncrypted）的文件与不支持的格式给出明确提示并回退下载。暂不支持 odt/ods/odp 与音视频；xls 按 BIFF8（Excel 97-2003）解析，更老的 BIFF5/7 尽力而为；doc 只提取正文与表格文本，不含页眉页脚/脚注/修订。文本编码自动识别 UTF-8 / GBK。全部在手机端解析（自研轻量 OLE2/BIFF/Word/PPT 解析器，无第三方大库），不经过额外服务。
- **受保护文件审批**　服务端受保护文件（如 SOUL.md、AGENTS.md）的写入请求每次都需要在手机上单独审批，当前只有「允许一次 / 本会话允许 / 拒绝」，没有「始终允许」；受保护范围由服务端策略决定。
- 在「智能体 → 编辑」中设置显示名、简介、角色指令、头像、默认模型和工具集。需要支持 profiles.list、profiles.describe、profiles.configure 和头像读写的网关。手机图片上限 15 MB，居中裁为 256 像素方形，保存时上传。各项分别提交，部分失败时请重新打开核对。
- **Hermes 服务器**　在「智能体」中打开连接设置，填写 Dashboard 地址和登录信息。使用支持 Profile 路由的 Hermes，可列出、创建、切换服务器智能体。新建时填写角色指令，在服务器配置模型和凭据。会话、项目与技能随 Profile 切换。旧服务可选默认会话。
- **API 直连**　在「智能体 → API 直连」填写 HTTPS Base URL（如 `https://api.example.com/v1`）、模型 ID 和独立 API Key。支持允许第三方客户端使用的 OpenAI 兼容 Chat Completions 流式接口，采用 Bearer 鉴权。按供应商的 Token Plan 或用量计费。
- 直连只提供文本聊天。当前对话和密钥加密保存在手机上，发送时会将问题和已完成的上下文提交给所选端点。点击回复下的「另存到手机」选择 Markdown 文件位置。清空聊天会删除当前直连记录，移除配置还会清除密钥。
- 调试包使用 `.preview` 后缀，可与正式版并存。
- 2.0 起会话工作目录由「项目」决定：新建或编辑项目时浏览服务器目录并设为主目录，新会话即从该目录开始；未选项目时由服务器分配默认目录。设置页不再有手填的「非项目会话目录」。
- 下方服务器指南自 1.0.1 沿用，已按 2.0 更新；1.0.1 的签名与升级说明保留在「升级与签名」。

---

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

应用里**没有任何预置服务器、账号或密钥**：装上之后是一张白纸，服务地址、账户、局域网解析地址由你在设置里填写。工作目录在项目中管理。凭据用 Android Keystore 加密保存在本机，不会发往第三方。

> 只有 OpenAI 兼容接口不够。聊天走 Dashboard 的 WebSocket，需要一个能登录的 Hermes Dashboard（见[服务端要求](#服务端要求)）。

## 功能一览

| | 功能 | 说明 |
| --- | --- | --- |
| 💬 | **流式聊天** | 实时输出，可随时停止；断连后一键「刷新会话」取回服务器已完成的回复 |
| 📊 | **原生 Markdown** | 表格、标题、强调、列表、引用、代码块、链接；宽表格与长代码行可在消息内左右滑动 |
| 🗂️ | **项目与会话** | 按项目发起或继续对话，切换项目即时更新历史；会话列表带条数与模型 |
| 📁 | **文件收发** | 浏览工作目录、上传下载文件（单个上限 100 MiB），可把文件直接引用进聊天 |
| 👁️ | **产物预览** | 结果卡内直接预览 Markdown、文本、代码、图片、PDF 与 csv/tsv/xlsx/xls/docx/doc/pptx/ppt（含 Office 97-2003 旧版二进制与伪 .xls），全部端侧解析；不支持的格式回退下载 |
| 🧠 | **模型与思考强度** | 打开选择器即刷新目录，按模型或提供商搜索；切换影响服务端配置 |
| 🧩 | **技能** | 查看服务端已安装技能，输入 `/` 直接调用 |
| 🤖 | **智能体与档案** | 列出、新建、切换服务端档案；编辑显示名、简介、角色指令、头像、默认模型与工具集；创建中断后可「核查并补齐」，不重复创建 |
| 🌿 | **项目 Git** | 查看分支、待提交变更与逐文件差异，确认后由服务器提交全部待提交变更（不推送） |
| 🗑️ | **项目移除与恢复** | 长按项目仅从本机移除，可在「已移除」中恢复；服务器工作区、文件与历史会话保留 |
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

2. **准备服务端**：已核对的版本为 **Hermes Agent v0.22.5**。先在服务端配置能工作的模型，并准备一个服务账户可读写的**已有绝对目录**作为项目工作区（建议每个项目用单独的子目录）。未选项目时由服务器分配默认目录，无需手填会话目录。

3. **开启 Dashboard 登录**：在可信局域网或自己的 VPN 内启用远程认证与内置 **basic 用户名/密码**。为手机提供受信任的 **HTTPS** 入口，代理须转发 Cookie 与 WebSocket Upgrade，并允许访问 `/api/ws`。文件目录须同时满足服务系统权限与 Dashboard 文件访问范围。仅启用 OAuth、OIDC 或本机免登录模式无法使用此版本的登录流程。[上游 Dashboard 配置](https://github.com/NousResearch/hermes-agent/blob/v0.22.5/website/docs/user-guide/features/web-dashboard.md)

4. **可选：API 连接测试**。在服务端启用 `API_SERVER_ENABLED=true`，自行生成 `API_SERVER_KEY`，启动或重启 `hermes gateway` 并提供 HTTPS 入口。供应商的 API key 或订阅凭据留在 Hermes 服务端。[上游 API Server 配置](https://github.com/NousResearch/hermes-agent/blob/v0.22.5/website/docs/user-guide/features/api-server.md)

5. **填写设置**：

   | 设置项 | 示例 | 说明 |
   | --- | --- | --- |
   | 服务器地址（含 `/v1`） | `https://api.example.org/v1` | 仅用于「测试连接」 |
   | API 密钥 | 你的 `API_SERVER_KEY` | 本机加密保存 |
   | Dashboard HTTPS 地址 | `https://dashboard.example.org` | 聊天、项目、文件都走这里 |
   | Dashboard 用户名 / 密码 | 启用 Dashboard 时设置的账户 | 密码留空表示沿用已保存值 |
   | 项目工作区目录 | `/srv/hermes/notes` | 在「项目 → 新建/编辑 → 浏览服务器目录」中选择，不在设置页手填 |
   | 连接方式 | 系统 / VPN 或局域网 | 局域网模式把域名解析到你填的内网 IP，TLS 仍校验原域名 |

   两个服务可以共用一个域名，端口按部署填写。使用 WireGuard 等隧道时先在手机上连好自己的隧道；两个入口分属不同主机时把 IP 留空，让系统分别解析。

6. **保存 → 测试连接 → 登录 Dashboard**，回到聊天页新建会话发一条短消息。API 测试成功只说明模型列表入口可达；实际聊天还需要 Dashboard 登录和 WebSocket。需要指定工作目录时，先在「项目」里新建或选择一个项目。

## 服务端要求

| 功能 | 客户端使用的契约 |
| --- | --- |
| API 连接测试 | Bearer 鉴权的 `GET /v1/models`。源码还包含 `/v1/chat/completions` SSE 实现，1.0.x 聊天界面使用下述 WebSocket。 |
| 登录与聊天 | `POST /auth/password-login`（JSON 中 `provider=basic`），会话 Cookie，`POST /api/auth/ws-ticket`，`WSS /api/ws`。JSON-RPC 使用 `session.create`、`session.resume`、`prompt.submit`，消费流式事件。 |
| 项目与会话 | `GET /api/chat/workspaces`；`projects.create/get/update/add_folder/remove_folder/set_primary/delete`。`GET /api/sessions`、单会话详情与 messages；删除先取 mutation-snapshot，随请求提交版本及请求标识。 |
| 文件 | `GET /api/files?path=…`，multipart `POST /api/files/upload-stream`，`GET /api/files/download`。每个上传文件最多 100 MiB。 |
| 模型 | `GET /api/model/options?refresh=true`、`/api/model/info`、`/api/config`，`POST /api/model/set`。模型切换影响服务端配置。 |
| 技能 | `GET /api/skills` 展示已安装项。`commands.catalog` 区分可调用技能，`command.dispatch` 分发所选命令。 |
| 智能体档案 | `profiles.list`、`profiles.describe`、`profiles.configure`、`profiles.get_asset`、`profiles.set_asset`；新建走 `POST /api/profiles`（`no_skills`、`mirror_credentials`、`share_auth`）。 |
| 项目 Git | `/api/git/worktrees`、`/api/git/status`、`/api/git/review/list`、`/api/git/file-diff`、`/api/git/review/diff`、`/api/git/review/stage`、`/api/git/review/commit`（`push=false`）。 |
| 审批 / 追问 | 通过 `approval.request` / `clarify.request` 标准事件（非请求帧）传送到客户端，由 `InteractionPrompt` 卡片展示；`approval.respond` / `clarify.respond` RPC 回传。 |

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

Wrapper 固定 Gradle 8.9 并校验分发包 SHA-256。AGP 8.5.2、Kotlin 2.0.21，包名 `com.personalhub.hermesclient`，当前源码 versionName 2.0.0-beta14、versionCode 49；已发布的正式版仍为 1.0.1 / versionCode 26。首次构建需要访问 Gradle 分发站点与配置中的 Maven 仓库（含阿里云公共镜像）。Windows 使用 `gradlew.bat`。

- 调试包：`app/build/outputs/apk/debug/app-debug.apk`，使用开发者本机调试证书。
- 正式包：`app/build/outputs/apk/release/app-release-unsigned.apk`，需签名后方可安装。

干净检出的两次独立构建产出逐字节一致的未签名 APK；签名后哈希随证书变化。

## 已知限制

- **审批与追问**：approval.request / clarify.request 通过网关 WebSocket 的标准事件流传送（`PendingControls.publish()`，非 server→client 请求帧），客户端无需声明 `client.capabilities`。回传走 `approval.respond` / `clarify.respond` RPC，卡片已正常可用，不依赖能力广告。仅通过 `OldPromptWire` 中继的旧客户端才被转译。
- **模型切换是全局的**：`POST /api/model/set` 会写服务器配置，影响所有端的新会话，不是单会话设置。
- **真机端到端未验证**：首次安装、真实账号对话、卸载重装的升级路径仍待在真机核对；2.0 的覆盖安装目前只在 Android 14 模拟器上验证。
- 桌面图标已提供 monochrome 层（Android 13+ 主题图标），三套图标可在「设置 → 外观」切换。

## 隐私与安全

- 不内置任何服务器地址、账号、密钥或统计上报。
- 凭据存于 `EncryptedSharedPreferences`（Android Keystore，AES256）；保存后逐项读回校验，读回不一致会提示重试，而不是拿未确认的值登录。
- 密码框打开时为空，留空沿用已保存值；用户名或密码为空时在前端拦下，不向服务器发送空字符串。
- 登录请求单飞 + 失败退避（401 等 15 秒、429 等 65 秒），避免并发重试触发服务端限流。
- `allowBackup=false`；登录请求不跟随重定向，遇 3xx 会提示填写最终地址。

## 升级与签名

Android 以应用 ID 和签名身份判断能否覆盖安装。本版沿用包名 `com.personalhub.hermesclient`，但与旧调试包证书不同：**旧调试版需要先卸载再安装**。卸载会清除手机上的连接设置、加密凭据与外观设置；服务器上的会话、项目和文件不受影响，重新登录即可继续。若要与旧版并存，只能改用不同的应用 ID 自行构建。

2.0 的 `.preview` 调试包与个人测试包使用开发者本机调试证书，与 1.0.1 的正式证书不同，两者之间同样无法覆盖安装，需要先卸载。同一调试证书、versionCode 递增的 2.0 测试包之间可以直接覆盖升级，本机设置与加密凭据保留。

Release 附件的签名证书指纹记录在 [RELEASE-v1.0.1.md](RELEASE-v1.0.1.md)，可用 `apksigner verify --print-certs` 自行核对。后续版本延续同一签名。

## 许可

本项目自身代码与素材以 [MIT](LICENSE) 发布。随包分发的第三方组件许可与素材来源见 [licenses/SOURCES.md](licenses/SOURCES.md) 与 [licenses/DEPENDENCIES.md](licenses/DEPENDENCIES.md)。启动图标为本项目自行设计，题材取自古典神话中的信使形象，不含任何第三方机构或品牌的标志。

本项目是独立客户端，与 Nous Research 无隶属关系。
