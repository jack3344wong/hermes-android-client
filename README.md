# Hermes 安卓客户端

用 Android 手机连接自己的 Hermes Agent，按项目继续会话、传送文件、切换服务端模型、查看或调用技能。界面为中文，支持浅色、深色、三套配色和消息字号。此项目为独立客户端。

聊天回复支持 Markdown 表格、标题、强调、列表、引用、代码和链接。宽表格及长代码行可在消息内左右滑动。

## 安装与首次连接

1. Android 8.0（API 26）及以上。发布后在 GitHub Releases 的 **v1.0.1 → Assets** 下载签名 APK 和同版本的 SHA256SUMS。在电脑上运行 `sha256sum -c SHA256SUMS` 核对下载内容，再在手机打开 APK 安装。
2. 准备自己的 Hermes Agent。已核对的版本为 **v0.22.5**。先在服务端配置能工作的模型，准备一个服务账户可读写的已有绝对目录作为非项目会话目录。建议使用单独的子目录。
3. 在可信局域网或自己的 VPN 内启用 Dashboard 的远程认证和内置 **basic 用户名/密码**。交互启动 Dashboard 并绑定受限私网接口时，可按提示选择用户名和密码。为手机提供受信任的 HTTPS 入口，代理须转发 Cookie 和 WebSocket Upgrade，并允许访问 `/api/ws`。文件目录须同时满足服务系统权限和 Dashboard 文件访问范围。仅启用 OAuth、OIDC 或本机免登录模式无法使用此版本的登录流程。[上游 Dashboard 配置](https://github.com/NousResearch/hermes-agent/blob/v0.22.5/website/docs/user-guide/features/web-dashboard.md)
4. 如需使用设置中的 API 连接测试，在服务端启用 `API_SERVER_ENABLED=true`，自行生成 `API_SERVER_KEY`，启动或重启 `hermes gateway` 并提供 HTTPS 入口。供应商的 API key 或订阅凭据留在 Hermes 服务端。[上游 API Server 配置](https://github.com/NousResearch/hermes-agent/blob/v0.22.5/website/docs/user-guide/features/api-server.md)
5. 打开手机设置。API 地址示例为 `https://api.example.org/v1`，密钥填写自己的 `API_SERVER_KEY`。Dashboard 地址示例为 `https://dashboard.example.org`，填写其用户名、密码和第 2 步的工作目录。端口随部署填写。两个服务可以共用域名。
6. 默认“系统 / VPN”使用手机 DNS。使用 WireGuard 时先在手机建立自己的隧道。若需要覆盖解析，填写所选模式的 IP；两个入口会共用该 IP，TLS 仍校验各自域名。分属不同主机时留空，让系统分别解析。
7. 点 **保存** 后设置页重新打开。点 **测试连接** 核对 API，再点 **登录 Dashboard**。回到聊天页，新建会话并发送一条短消息。API 测试成功只说明模型列表入口可达，实际聊天还需要 Dashboard 登录、工作目录和 WebSocket。

## 服务端接口和验证范围

| 功能 | 客户端使用的契约 |
| --- | --- |
| API 连接测试 | Bearer 鉴权的 GET /v1/models。源码还包含 /v1/chat/completions SSE 实现，1.0.0 聊天界面使用下述 WebSocket。 |
| 登录与聊天 | POST /auth/password-login（JSON 中 provider=basic），会话 Cookie，POST /api/auth/ws-ticket，WSS /api/ws。JSON-RPC 使用 session.create、session.resume、prompt.submit，消费流式事件。 |
| 项目与会话 | GET /api/chat/workspaces；projects.create/get/update/add_folder/remove_folder/set_primary/delete。GET /api/sessions、单会话详情与 messages；删除先取 mutation-snapshot，随请求提交版本及请求标识。 |
| 文件 | GET /api/files?path=…，multipart POST /api/files/upload-stream，GET /api/files/download。每个上传文件最多 100 MiB。 |
| 模型 | GET /api/model/options?refresh=true、/api/model/info、/api/config，POST /api/model/set。模型切换影响服务端配置。 |
| 技能 | GET /api/skills 展示已安装项。commands.catalog 区分可调用技能，command.dispatch 分发所选命令。 |

在上游 v0.22.5（bf0203a）源码隔离环境中，以临时账户按客户端协议验证了 basic 登录、Cookie、取票、WebSocket、技能目录、项目创建、带指定 cwd 的会话创建、会话列表、文件列表和上传下载内容一致、模型信息及目录刷新。相关上游测试 107 项通过。测试使用初始化过的会话数据库；空环境尚未初始化时，会话列表曾返回 503。上述路径使用上游内置实现。更早版本的最低兼容界限、实际模型调用和手机端到端体验尚未验证。

## 从源码构建

需要 JDK 17、Android SDK Command-line Tools、Platform 34 和 Build Tools 34.0.0。将 ANDROID_HOME 指向自己的 SDK 目录。首次构建需要访问 Gradle 分发站点和 Gradle 配置中的 Maven 仓库（含阿里云公共镜像）。Windows 使用 gradlew.bat。

```sh
sdkmanager "platforms;android-34" "build-tools;34.0.0"
./gradlew --version
./gradlew --no-build-cache :app:assembleDebug :app:assembleRelease :app:lintRelease
```

Wrapper 固定 Gradle 8.9 并校验分发包 SHA-256。AGP 8.5.2、Kotlin 2.0.21，包名 com.personalhub.hermesclient，versionName 1.0.1，versionCode 26。调试包在 app/build/outputs/apk/debug/app-debug.apk，使用开发者本机调试证书。正式构建在 app/build/outputs/apk/release/app-release-unsigned.apk，需签名后方可安装。不同签名产生不同校验值。

## 升级与许可

Android 以应用 ID 和签名身份判断能否覆盖安装。旧调试版换用同包名、新证书时，普通安装流程需要先卸载。卸载会清除本机连接设置、加密凭据、外观设置等应用数据。请先确认自己能取回连接信息并检查服务器历史会话。卸载手机应用不会删除服务器上的项目、文件和已保存的会话。若改用独立应用 ID，可并行安装，两个应用各自配置；后续正式更新应延续正式签名。

素材来源与第三方许可见 [来源清单](licenses/SOURCES.md)。本项目自身代码与素材以 [MIT 许可证](LICENSE) 发布。
