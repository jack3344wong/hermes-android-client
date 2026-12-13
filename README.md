<p align="center"><b>简体中文</b> · <a href="README.en.md">English</a></p>

![Hermes Android · 离开电脑，接着做](docs/assets/cover-zh.svg)

<p align="center"><strong>让服务器上的 Hermes 继续干活。你在手机上看进度、处理审批、检查结果。</strong></p>

<p align="center">
  <a href="https://github.com/jack3344wong/hermes-android-client/releases/download/v2.0.0-beta14/HermesClient-2.0.0-beta14.apk"><strong>↓ 下载 Android 2.0 Beta 14 · APK</strong></a>　·　
  <a href="https://github.com/jack3344wong/hermes-android-client/releases/tag/v2.0.0-beta14">更新说明</a>　·　
  <a href="https://github.com/jack3344wong/hermes-android-client/releases/download/v2.0.0-beta14/SHA256SUMS">SHA-256</a>　·　
  <a href="https://github.com/jack3344wong/hermes-android-client/releases/tag/v1.0.1">稳定版 1.0.1</a>
</p>

<p align="center"><sub>Android 8.0+　·　8.34 MiB　·　预发布版，可从公开版 1.0.1 覆盖升级</sub></p>

## 先试一次代码审查

在手机上打开一个有改动的 Git 项目，给 Hermes 发一句话。

> 看看当前还没提交的改动。找出最容易出问题的一处，告诉我文件名、原因和最短复现步骤。先别改代码。

读完回复，点右上角的 **Git**，对着逐文件差异核实它的判断。想追问，回到原会话就能接着聊。服务器发来审批时，手机上可以直接允许或拒绝。

## 选一种连接方式

| 你手头有 | 打开「智能体」后 | 可以体验 |
| --- | --- | --- |
| 自己部署的 [Hermes Agent](https://github.com/NousResearch/hermes-agent) | 选 **Hermes 服务器**，填写 Dashboard HTTPS 地址、用户名和密码，保存并登录 | 切换智能体、调用技能、接续项目会话、审查 Git 差异、收发文件 |
| 兼容 OpenAI 的 API Key | 选 **API 直连**，填 HTTPS Base URL、模型 ID 和 Key，点「保存并聊天」 | 无需部署 Hermes，即可流式聊天、把回复另存为 Markdown |

直连仅支持文本，需供应商支持流式 Chat Completions。问题和上下文会发往你选的端点，费用由供应商收取。应用不附送模型或密钥。

[配置 Dashboard、VPN 和工作目录](docs/guide.zh.md) · [从源码构建](docs/guide.zh.md#从源码构建) · [隐私与签名](docs/guide.zh.md#隐私与安全)

## 从对话到文件

<table>
<tr><td align="center" width="33%" valign="top"><strong>对照方案</strong><br><br><img src="docs/assets/chat-light.png" alt="对照方案" width="248"></td><td align="center" width="33%" valign="top"><strong>调用技能</strong><br><br><img src="docs/assets/skills.png" alt="调用技能" width="248"></td><td align="center" width="33%" valign="top"><strong>预览工作簿</strong><br><br><img src="docs/assets/workbook.png" alt="预览工作簿" width="225"></td></tr>
</table>

上图使用模拟器演示数据，部分界面来自早期版本。点对话里的「预览」，可以在手机上打开代码、Markdown、图片、PDF、CSV 和 Office 文件，包括旧版 `.xls`、`.doc`、`.ppt`。返回时保留原来的阅读位置。

**试用前留意**　新建服务器智能体时，默认勾选的共享凭据可能复制服务密钥。请先核对权限和工具集。Git 提交会包含仓库里全部待提交改动，不会推送到远端。

## 你会把哪一步留在手机上？

试完之后，欢迎[开一个 Issue](https://github.com/jack3344wong/hermes-android-client/issues/new)。最想听的是你在哪一步还得回到电脑，以及当时希望手机能做什么。遇到问题请附 Android 版本、连接方式和复现步骤，隐去地址、账号和密钥。

独立开发的 [Hermes Agent](https://github.com/NousResearch/hermes-agent) 安卓客户端，与 Nous Research 无隶属关系。 [MIT](LICENSE) · [第三方许可](licenses/SOURCES.md)
