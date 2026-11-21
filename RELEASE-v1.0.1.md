# Hermes 安卓客户端 v1.0.1

首次公开发布，适用于 Android 8.0 及以上，versionCode 26。

- 实时及历史回复支持 Markdown 排版，宽表格可横向滑动，代码块保留原始符号。
- 连接自己的 Hermes API 和 Dashboard。服务地址、账户、网络解析地址与非项目工作目录均由使用者设置。
- 按项目发起或继续聊天，浏览工作目录、上传下载文件，查询和调用服务端技能。
- 打开模型选择器时刷新目录，可按模型或提供商搜索。设置中可调整显示模式、主题配色和消息字号。
- 相较 1.0.0 候选，更新了启动图标：改用新绘制的矢量前景配合深蓝底色，并补齐各密度位图。

首次安装请按 [连接说明](README.md) 配置受信任的 HTTPS 入口及 Dashboard basic 登录。仅有 OpenAI 兼容接口无法完成此版本的聊天流程。服务端验证基线为 Hermes Agent v0.22.5。

**从旧调试版升级**：本版与旧调试包同为 `com.personalhub.hermesclient`，但签名证书不同，无法直接覆盖安装。请先记下服务器地址、账户、工作目录并确认可重新取得凭据，再卸载旧版安装本版。卸载会清除手机上的连接设置、加密凭据和外观设置；服务器上的已保存会话、项目和文件不受影响，重新登录后可继续访问。若两个应用需要并存，只能改用独立的应用 ID。

**验证范围**：已从干净源码构建并运行 Release Lint；已在隔离的上游服务端完成协议检查。手机首次安装、真实模型切换与对话、外观重启持久化、局域网与 WireGuard 切换、最终签名包装升级均待实测。

正式签名已完成。Release 附件包含 `HermesClient-1.0.1.apk` 与对应的 `SHA256SUMS`。

- APK SHA-256：`b2d7bec32aa2b93a3b8bd164a1bb0fc73631762aec1f6e91d0a1bf183a92cd42`
- 签名证书 SHA-256：`d81f1b4dd67bad9bab704cf1381751deccf8b13a8bbf053350e58c0eb35ae796`
- 证书主体：`CN=Hermes Android Contributors, OU=Android client, O=Hermes Android Contributors, C=CN`

后续版本沿用同一签名证书。