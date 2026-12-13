<p align="right">简体中文　/　<a href="README.en.md">English</a></p>

![Hermes for Android · 对话与技能目录](docs/assets/hermes-zh.png)

<p align="center"><a href="https://github.com/jack3344wong/hermes-android-client/releases/download/v2.0.0-beta14/HermesClient-2.0.0-beta14.apk"><strong>下载 Beta 14 ↓</strong></a> · <a href="https://github.com/jack3344wong/hermes-android-client/releases/tag/v2.0.0-beta14">版本说明</a> · <a href="https://github.com/jack3344wong/hermes-android-client/releases/tag/v1.0.1">稳定版&nbsp;1.0.1</a></p>
<p align="center"><sub>Android 8.0+　 /　 8.34 MiB　 /　 <a href="https://github.com/jack3344wong/hermes-android-client/releases/download/v2.0.0-beta14/SHA256SUMS">SHA-256</a>　 /　 MIT</sub></p>

出门前，你让 Hermes 排查一条偶尔失败的测试。地铁上打开手机，原来的项目、对话和运行进度都在。它有两个修复思路，正等你选。你回一句「先补一个能稳定复现的测试」，然后继续看它跑。

**Hermes for Android** 是 [Hermes Agent](https://github.com/NousResearch/hermes-agent) 的独立原生客户端。工具和项目留在你的服务器上，模型由服务器配置。手机负责接续会话、回应审批、检查改动和打开结果。

只有 API Key 也能试。打开 **智能体 → API 直连**，填入 HTTPS Base URL、模型 ID 和密钥，点「保存并聊天」。直连支持流式文本对话和 Markdown 导出。下面的项目功能需要连接 Hermes 服务器。

## 一个项目，几位分工不同的智能体

给负责排查的智能体开放终端，给负责写文档的智能体配好写作技能。每个档案都可以设置角色指令、头像、默认模型和工具集。切换档案，会话、项目和技能也跟着切换。

<p align="center"><img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_03.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_06.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_07.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_08.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_09.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_10.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_11.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_18.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_19.png"> <img width="7%" alt="" src="app/src/main/res/drawable-nodpi/agent_20.png"></p>

从 20 个预设头像里挑一个，或者上传自己的图片。创建时网络中断，可以点「核查并补齐」。在对话框旁打开「技能」，按名称或说明搜索，也可以从最近用过的技能里选。

新档案默认勾选共享凭据，可能复制模型和工具的服务密钥。创建前请核对共享选项和工具权限。

## 审批和追问，留在原对话里

任务执行时，可以查看工具进度，也可以随时停止。Hermes 需要确认操作，审批就出现在输入框上方。需要你补充信息时，点选答案或直接写下自己的要求。

![一次性审批与自定义回答](docs/assets/decisions.png)

审批选项由服务器决定。写入 `SOUL.md`、`AGENTS.md` 等受保护文件时，服务器可以要求每次单独确认。切回会话，客户端会恢复仍在进行的任务状态。

## 看完差异，再决定要不要提交

在项目里选一个服务器目录，新会话就从这里开始。试着让 Hermes 做一次只读审查。

> 检查还没提交的改动。找出一个最可能引发回归的地方，给出文件名、触发条件和最短复现步骤。先别改代码。

打开会话右上角的 **Git**，查看分支、变更列表和逐文件差异。发现可疑的地方，回到原会话追问。如果审查期间工作区又有变化，提交前需要刷新核对。

**提交全部变更** 会把当前仓库的所有待提交改动和新文件一起提交到服务器上的当前分支。不会自动推送。

## 结果出来了，点开就能看

对话里的文件可以直接预览。读完报告、查看其他工作表，按返回就回到刚才那条消息。也可以下载原件，或把服务器上的文件引用到下一轮对话。

![手机端实测界面 · Markdown、Excel 97–2003 和 Word 文档](docs/assets/previews.png)

- **文本和代码**　Markdown 表格、代码块、UTF-8 和 GBK 文本。大文件先展示前 512 KB。
- **表格和文档**　CSV、TSV、Excel、Word 和 PowerPoint，包括旧版 `.xls`、`.doc`、`.ppt`。表格显示已缓存的公式结果，幻灯片按页阅读。
- **图片和 PDF**　图片支持双指缩放，PDF 逐页加载。图片和 Office 文件上限 20 MB，PDF 上限 50 MB。

有些老系统导出的 `.xls`，打开后其实是 HTML 表格或 SpreadsheetML。客户端会检查文件内容，识别这两种格式。预览在手机上完成，无需把文件交给第三方转换服务。加密文件和复杂排版建议下载原件查看。

<sub>截图来自 Android 14 模拟器，使用演示数据。不同版本和主题的界面会略有差异。</sub>

## 接入自己的 Hermes

1. 准备能正常对话的 Hermes Agent。手机需要通过可信 HTTPS 访问 Dashboard，支持用户名密码登录及 WebSocket。
2. 打开 **智能体 → Hermes 服务器 → 服务器连接与外观设置**，填入 Dashboard 地址、用户名和密码，保存后登录。使用 VPN 时先接通隧道。
3. 选择智能体，打开已有会话，或新建项目并选择服务器工作目录。普通会话沿用服务器默认目录。

[连接与部署指南](docs/guide.zh.md)　·　[从源码构建](docs/guide.zh.md#从源码构建)　·　[隐私与安全](docs/guide.zh.md#隐私与安全)

<details>
<summary>给开发者的实现细节</summary>

- Kotlin 与 Jetpack Compose 原生界面。服务端模式通过 Dashboard 获取会话票据，再通过 WebSocket 收发流式事件、审批和追问。
- API 直连使用兼容 OpenAI 的 Chat Completions 流式接口。密钥和当前对话加密保存在手机上。请求会把问题和上下文发送给所选端点，费用由供应商收取。
- Office 预览用 Kotlin 解析 OOXML 和 OLE2。旧版 Excel 读取 BIFF8，Word 按 Piece Table 重建正文，PowerPoint 提取每页文本。
- 公开版 1.0.1 与 Beta 14 使用同一签名证书。Android 14 模拟器已验证覆盖升级，回退通常需要卸载并清除本机数据。

</details>

## 想听听你的使用体验

**哪一步让你又打开了电脑？** 如果愿意，欢迎[留一条反馈](https://github.com/jack3344wong/hermes-android-client/issues/new)，说说当时在做什么、卡在哪里，以及你期待手机怎么处理。复现问题时请附 Android 版本和连接方式，记得隐去账号、地址和密钥。

[MIT 许可](LICENSE)　·　[第三方来源](licenses/SOURCES.md)　·　独立项目，与 Nous Research 无隶属关系。
