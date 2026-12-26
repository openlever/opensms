<div align="center">

# OpenSMS

**简体中文** · [English](README.en.md)

**开源短信桥 · Android 原生单卡短信归档与飞书机器人零服务端桥接工具**

无需部署公网服务器，将可信 Android 手机上指定 SIM 卡的新短信加密归档到本机，<br/>
并通过飞书企业自建应用长连接按角色受控推送、查询或发信。

<p>
  <a href="https://github.com/openlever/opensms/stargazers"><img src="https://img.shields.io/github/stars/openlever/opensms?style=for-the-badge&logo=github&color=0F766E" alt="GitHub Stars" /></a>
  <a href="https://github.com/openlever/opensms/network/members"><img src="https://img.shields.io/github/forks/openlever/opensms?style=for-the-badge&logo=github&color=115E59" alt="GitHub Forks" /></a>
  <a href="https://github.com/openlever/opensms/issues"><img src="https://img.shields.io/github/issues/openlever/opensms?style=for-the-badge&logo=github&color=0D9488" alt="GitHub Issues" /></a>
  <a href="https://github.com/openlever/opensms/releases"><img src="https://img.shields.io/github/v/release/openlever/opensms?style=for-the-badge&include_prereleases&color=0284C7" alt="Latest Release" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-475569?style=for-the-badge" alt="MIT License" /></a>
</p>

<p>
  <img src="https://img.shields.io/badge/Android-API%2029--36-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android API 29-36" />
  <img src="https://img.shields.io/badge/Kotlin-2.1-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.1" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose Material 3" />
  <a href="https://github.com/openlever/opensms/actions/workflows/android.yml"><img src="https://img.shields.io/github/actions/workflow/status/openlever/opensms/android.yml?style=for-the-badge&logo=githubactions&logoColor=white&label=Android%20CI" alt="Android CI" /></a>
</p>

<p>
  <a href="#features">✨ 核心特性</a> ·
  <a href="#ui-preview">📱 界面预览</a> ·
  <a href="#architecture">🧭 架构与通道</a> ·
  <a href="#quickstart">🚀 快速开始</a> ·
  <a href="#commands">💬 私聊命令</a> ·
  <a href="#security">🛡️ 安全边界</a> ·
  <a href="#build">🛠️ 构建指南</a> ·
  <a href="#star-history">⭐ Star History</a>
</p>

<p><strong>⭐ 如果 OpenSMS 帮你省去了一台长期维护的公网转发服务器，欢迎点击右上角 <a href="https://github.com/openlever/opensms">Star</a> 支持项目持续迭代！</strong></p>

</div>

---

> [!NOTE]
> **当前版本 `v1.7.0`（`versionCode 9`）** · 应用包名 `io.github.openlever.opensms` · 最低支持 Android 10（API 29），`compileSdk 36.1` / `targetSdk 36` · 面向可信手机持有人通过侧载 / ADB 自用或小团队内部部署。项目不预置共享应用密钥，全部凭据保留在本机。

<a id="features"></a>

## ✨ 核心特性

| 能力模块 | 核心特性说明 |
| --- | --- |
| 📶 **指定单卡精准监听** | 按 Android 系统订阅 ID 监听单张已启用的实体 SIM 或 eSIM，忽略其他卡槽及无法确认来源的短信；自动合并长短信、按发送者/正文/时间/订阅去重，并本地 Room 归档（列表展示搜索结果最近 500 条；手动历史导入最多 1000 条且仅归档不触发推送）。 |
| ⚡ **零服务端飞书 / Lark 长连接** | 手机端原生 OkHttp WebSocket 直连飞书中国版（`open.feishu.cn`）或 **Lark 国际版（`open.larksuite.com`）**开放平台，支持区域切换、WebSocket 域名后缀核验、心跳、protobuf 分片合包与断线重连，无需公网主机、域名或回调 URL。 |
| 🔐 **三类角色 + RE2 正则鉴权** | 内置「管理员 / 普通用户 / 限定用户」分级访问控制，未登记用户默认拒绝；限定用户基于线性时间 [RE2/J](https://github.com/google/re2j) 引擎按标题（正文首行）或正文正则过滤；支持组织通讯录内存分页选人（固定 `open_id`）及手动登记，每次查询与重试均重新鉴权。 |
| 🔔 **管理员推送与每日心跳** | 长连接默认向所有已启用管理员私聊推送新短信，并按手机本地时间（默认 `09:00`，可在「权限」页调整或关闭）发送每日心跳（按本地日期去重，不含短信正文）。所有飞书消息统一采用 **Card 2.0** 纯文本组件，默认对独立 4–8 位数字脱敏（本机仍保留原文）。 |
| 📤 **可选管理员 `/send` 发信** | 默认关闭；经手机持有人显式开启并授予 `SEND_SMS` 后，管理员可通过 `/send 号码 正文` 经系统默认短信 SIM 直接提交，并配合 `/sendstatus 任务ID` 查询分段系统回执；按命令 ID 原子幂等，不自动重发。 |
| 🪝 **群 Webhook 单向备选** | 完整保留飞书 / Lark 群自定义机器人 Webhook 模式，支持官方 HTTPS 地址校验、签名、关键词前缀、设备标签、发送者/正文包含过滤、最多 8 次持久退避重试与人工重试；与长连接**互斥运行**，凭据独立保存。 |
| 🌐 **应用与机器人双语国际化** | 完整内置英文（默认）与简体中文界面资源（支持应用内一键切换「跟随系统 / 中文 / English」与 Android 13+ 系统级应用语言），并在「设置 → 监听与规则」提供独立的**机器人回复与卡片语言**选项（`中文` / `English`），覆盖私聊回复、管理员通知与群转发卡片。 |
| 🎨 **本地加密、M3 界面与自适应图标** | App Secret、Webhook 密钥与角色授权列表均由 Android Keystore（AES-GCM）本机加密并关闭云备份/设备迁移；纯原生 Jetpack Compose Material 3（无 WebView），五大紧凑单屏运维页面，配备 **Material You 自适应与单色主题图标**，支持深色模式、Android 12+ 动态取色、大字号缩放与横屏 `NavigationRail`。 |
| 🚀 **自动化 CI 与 GitHub Releases** | 内置防滥用安全门禁 CI（[`.github/workflows/android.yml`](.github/workflows/android.yml)）与标签触发的自动发版工作流（[`.github/workflows/release.yml`](.github/workflows/release.yml)），自动运行测试、Lint、APK 构建并附带 `SHA256SUMS.txt` 校验和。 |

---

<a id="ui-preview"></a>

## 📱 界面预览

应用面向高频运维场景设计，通过上下文顶栏、顶部分段切换与 `ModalBottomSheet` 渐进披露控制滚动深度，关键状态与常用操作一屏直达（以下为 Android 16 模拟器实拍预览，含模拟测试数据）：

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/images/zh/overview-light.png" alt="概览（浅色）" width="240" /><br/>
      <sub><b>概览（浅色）</b> · 状态主卡、指标条与检查清单</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/images/zh/overview-dark.png" alt="概览（深色）" width="240" /><br/>
      <sub><b>概览（深色）</b> · 原生 Material 3 深色主题</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/images/zh/messages-detail.png" alt="短信归档与详情" width="240" /><br/>
      <sub><b>短信归档</b> · 筛选列表与底部详情 Sheet</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/images/zh/connections.png" alt="飞书连接" width="240" /><br/>
      <sub><b>飞书连接</b> · 双模式分段切换与本机加密凭据</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/images/zh/access.png" alt="权限与通知" width="240" /><br/>
      <sub><b>权限与通知</b> · 用户授权、心跳与远程发信</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/images/zh/settings.png" alt="系统设置" width="240" /><br/>
      <sub><b>系统设置</b> · 系统权限、中英双语切换与本地数据</sub>
    </td>
  </tr>
</table>

---

<a id="architecture"></a>

## 🧭 架构与通道

### 数据流与双互斥通道

```mermaid
flowchart LR
    SIM["选定 SIM 卡 (实体 SIM / eSIM)"] --> RX["SmsReceiver (订阅 ID 过滤 / 长短信合并)"]
    RX --> DB[("Room 本地归档 (指纹去重)")]
    DB --> WM["WorkManager 串行队列 (持久重试)"]

    subgraph CH["双飞书通道 (互斥运行 / 凭据独立加密)"]
        direction TB
        LC["应用机器人长连接 (默认 / WebSocket + OpenAPI)"]
        WH["群自定义机器人 Webhook (备选 / HTTPS)"]
    end

    WM --> LC
    WM --> WH

    LC <--> ADMIN["管理员私聊 (新短信推送 / 每日心跳 / 全历史 / 可选 /send)"]
    LC <--> USERS["普通与限定用户私聊 (近 15 分钟最新 5 条 / RE2 正则)"]
    WH --> GROUP["指定飞书或 Lark 群 (单向 Card 2.0 汇报)"]
```

### 双连接模式对比

两种方式在 APK「机器人」页显式切换并**互斥运行**；切换时等待当前在途群请求结束（不阻塞新短信本地归档），归档旧待发队列、暂停自动汇报与旧连接，并关闭手机发信开关，两套凭据和角色配置分别保留。

| 维度 | 应用机器人长连接（默认） | 群自定义机器人 Webhook（备选） |
| --- | --- | --- |
| **定位** | 个人 / 小团队受控查询、管理员主动通知与远程发信 | 单向群内新短信汇报（群成员均可见内容） |
| **接入信息** | 企业自建应用 `App ID`、`App Secret`、绑定 `tenant_key` | 群自定义机器人 `Webhook URL`（可选签名密钥与关键词前缀） |
| **消息格式** | 飞书 Card 2.0（纯文本组件 + 数字脱敏） | 飞书 Card 2.0（纯文本组件 + 数字脱敏 + 过滤规则） |
| **身份与角色控制** | 基于真实 `open_id` 校验，支持三类角色、时间窗与 RE2 正则 | 无个人身份校验，不提供角色权限保护 |
| **主动通知与心跳** | 默认向已启用管理员私聊推送新短信 + 每日本地心跳 | 仅按过滤规则向目标群单向汇报，无个人心跳 |
| **私聊命令与 `/send`** | 支持完整私聊命令及可选管理员 `/send` 发手机短信 | 不支持私聊命令与手机发信 |
| **服务端依赖** | 无需服务器，手机直连飞书 WebSocket | 无需服务器，手机直发飞书官方 HTTPS Webhook |

### 飞书角色权限矩阵

权限限制仅作用于飞书应用机器人私聊通道；手机本地 UI 作为可信持有人的管理控制台，默认无预置账号。

| 能力 / 命令 | 管理员 | 普通用户 | 限定用户 | 未登记用户 |
| --- | :---: | :---: | :---: | :---: |
| `/sms` 查询短信 | 全历史（搜索 / 分页） | 近 15 分钟最新 5 条 | 正则命中后近 15 分钟最新 5 条 | 拒绝 |
| `/history [页码]` | 全历史分页 | 拒绝 | 拒绝 | 拒绝 |
| `/detail 短信ID [内容页]` | 任意历史短信 | 当前可见 5 条内 | 当前正则可见 5 条内 | 拒绝 |
| `/retry [短信ID]` | 自身查询 / 任意短信 | 自身查询 / 当前可见短信 | 自身查询 / 当前正则可见短信 | 拒绝 |
| `/test` 连通性测试 | 允许 | 允许 | 允许 | 拒绝 |
| `/status` 状态查看 | 汇总统计与监听状态 | 本人角色与可见条数 | 本人角色与可见条数 | 拒绝 |
| 新短信自动推送 / 每日心跳 | 已启用管理员自动接收 | 不推送 | 不推送 | 不推送 |
| `/send` · `/sendstatus` | 持有人开启并授权后允许 | 拒绝 | 拒绝 | 拒绝 |
| `/delete` · `/monitor on\|off` | 删除本机副本 / 控制监听 | 拒绝 | 拒绝 | 拒绝 |
| `/whoami` · `/help` | 允许 | 允许 | 允许 | 允许 |

> [!TIP]
> **15 分钟窗口与 RE2 正则规则**：以短信实际接收时间为准（含 15 分钟边界、排除未来时间）。普通用户先固定最新 5 条再执行个人搜索；限定用户先用管理员保存的标题（正文首行）或正文 RE2 正则筛选（任一命中即放行，均空则拒绝，不支持回溯引用与环视）再取最新 5 条。撤权对后续查询、详情与重试即时生效，已发出的飞书消息无法追溯撤回。

---

<a id="quickstart"></a>

## 🚀 快速开始

部署 **OpenSMS** 只需三步：

1. **安装 APK**：从 [GitHub Releases](https://github.com/openlever/opensms/releases) 下载并校验 `SHA256SUMS.txt`，或在本地构建 Debug / Release APK，通过 ADB 安装到目标 Android 手机。
2. **配置飞书通道**：在 APK「机器人」页选择 **应用机器人长连接（默认）** 或 **群自定义机器人 Webhook（备选）** 并保存凭据。
3. **选择 SIM 并开启监听**：在「设置 → 监听 SIM」授予 SIM 列表权限、选中目标卡槽（也可在设置页随时切换界面语言），再开启短信监听与必要的通知/后台保活设置。

按需展开详细配置步骤：

<details>
<summary><strong>📌 方式一：应用机器人长连接配置（默认推荐，支持角色权限与主动通知）</strong></summary>

#### 1. 飞书开放平台最小权限清单

在飞书开放平台创建**企业自建应用**、开启**机器人能力**、将拟授权成员加入**应用可用范围**，并申请以下应用身份权限：

| 权限 / 配置项 | 标识 | 是否必选 | 用途 |
| --- | --- | :---: | --- |
| 接收单聊消息 | `im:message.p2p_msg:readonly` | 必选 | 接收用户私聊机器人发送的命令 |
| 以应用身份发消息 | `im:message:send_as_bot` | 必选 | 私聊回复 Card 2.0 查询结果、通知与心跳 |
| 接收消息事件 | `im.message.receive_v1` | 必选 | 通过长连接获取 `sender_id.open_id`、`message_id` 与租户 |
| 通讯录基础权限 | `contact:contact.base:readonly`<br/>`contact:user.base:readonly`<br/>`contact:department.base:readonly` | 可选 | 仅用于手机端「通讯录选人」分页浏览 |
| 员工 ID 字段权限 | `contact:user.employee_id:readonly` | 条件可选 | 授权范围接口 `user_ids` 受字段权限控制时补充（应用仍使用 `open_id`） |

> 启用通讯录选人时，须同时审批**通讯录数据权限范围**（应用可用范围不能替代）。仅在内存按页加载，不会自动向组织成员赋权；无需任何 Android 手机联系人权限。不开启通讯录权限时，可通过 `/whoami` 手动添加 `open_id`。

#### 2. 手机端六步接入流程

1. 打开 APK「机器人」页，选择**应用长连接**与对应服务区域（**飞书中国版**或 **Lark 国际版**），填写 `App ID` 与 `App Secret`（`tenant_key` 首次可留空），保存后点击**「开启飞书直连」**。
2. 在飞书开放平台「事件与回调」选择**「使用长连接接收事件」**，订阅 `im.message.receive_v1`，创建版本并发布。（若控制台提示未检测到客户端，保持手机直连开启后重试保存。）
3. 在飞书私聊该机器人发送 `/whoami`，将返回的 `tenant_key` 填回 APK 保存。（绑定或更换租户会自动清空旧授权。）
4. 进入 APK「权限」页，通过**「通讯录选人」**或手动填入 `/whoami` 返回的 `open_id`，为成员分配角色（限定用户另配 RE2 正则）并保存，随后恢复长连接。
5. 进入「设置 → 监听 SIM」，点击**「授权读取」**并选中一张已启用的实体卡或 eSIM，随后开启短信监听并授予 `RECEIVE_SMS` 权限。
6. 在「权限 → 通知与发信」按需调整管理员通知开关与每日心跳时间；如需管理员远程发短信，由手机持有人开启对应开关并授予 `SEND_SMS`（使用系统默认发信 SIM）。

</details>

<details>
<summary><strong>🪝 方式二：群自定义机器人 Webhook 配置（单向群汇报备选）</strong></summary>

> 群自定义机器人仅做单向群汇报，群内所有成员均可看到内容，不具备三类角色私聊鉴权能力。

1. 在目标飞书 / Lark 群中添加**「自定义机器人」**，复制该群的 Webhook URL；若开启签名校验，同时复制签名密钥。
2. 在 APK「机器人」页切换至**群 Webhook**（系统将确认群内成员可见并先暂停自动发送），粘贴 Webhook URL 与可选签名密钥，保存并点击**测试连接**。
3. 若机器人启用了关键词校验，请将关键词填入前缀；建议开启手机自动校准网络时间，避免签名时间戳过期。
4. 进入「设置 → 监听与规则」选择监听 SIM、配置脱敏与发送者/正文过滤规则，开启**「群 Webhook 自动汇报」**，再开启短信监听。
5. 按手机厂商系统设置允许自启动与后台运行，放宽电池优化。收到普通新短信后，在「短信」页核对送达状态与错误信息。

> 手动导入历史短信会单独申请 `READ_SMS` 且导入后**不会自动转发**；人工手动转发单条历史/过滤/失败记录时，会弹出群转发二次确认，沿用当前脱敏配置并忽略过滤条件。

</details>

<details>
<summary><strong>📲 ADB 侧载安装与受限权限说明</strong></summary>

`RECEIVE_SMS` 与 `READ_SMS` 属于 Android 的 *hard restricted* 权限，部分手机自带安装器默认不允许普通侧载 APK 获得此类权限。在自有测试或自用设备上，推荐使用支持受限权限白名单的 ADB 安装命令：

```sh
# 若从 GitHub Releases 下载，建议先校验 SHA-256
sha256sum -c SHA256SUMS.txt

adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- 安装后仍须在应用内完成标准运行时权限授权。
- **不要**使用 `adb install --restrict-permissions`（该参数会禁用安装时的受限权限白名单）。
- 若设备受企业 MDM 或系统策略限制禁止授予短信权限，应用不会也不应尝试绕过。

</details>

<details>
<summary><strong>⬆️ 从旧版升级注意事项（含包名迁移与 v1.6.0）</strong></summary>

- **包名迁移至 `io.github.openlever.opensms`**：OpenSMS 使用新的应用包名，无法直接覆盖安装早期使用旧包名的历史构建；如从旧包名迁移，请全新安装 OpenSMS 并重新配置飞书凭据与监听 SIM，确认无误后再卸载旧版。
- **升级到 v1.6.0**：首次启动后监听会自动处于暂停状态，进入「设置」选中要监听的单张 SIM 并重新开启即可。既有的历史短信、队列记录、机器人凭据与角色授权全部保留。
- **更换卡槽或 eSIM**：单卡监听按 Android 订阅 ID 绑定，只影响之后收到的新短信。如果换卡或切换 eSIM 配置导致系统分配了新的订阅 ID，请重新选卡。
- **升级自 v1.5.0**：数据库 v5 迁移会清理旧版未确认的 `/send` / `/confirm` / `/cancel` 草稿，避免升级后误自动发送手机短信；如需发送，重新发送一条 `/send` 命令即可。
- **升级自 v1.1**：需在手机端填写本机管理的真实 `App Secret` 并手动开启直连。

</details>

---

<a id="commands"></a>

## 💬 私聊命令参考

应用机器人长连接支持在飞书私聊中直接使用斜杠命令；全部响应统一以 **Card 2.0** 返回，受**单用户 12 条/分钟、全局 1000 条/5 分钟**限流保护，命令 5 分钟后过期，回复失败自动最多重试 8 次（每次重试均重新核对权限）。

<details>
<summary><strong>📋 展开查看全部飞书私聊命令语法与说明</strong></summary>

| 命令 | 权限角色 | 说明 |
| --- | --- | --- |
| `/whoami` | 所有人（含未登记） | 返回当前账号在本应用下的 `open_id` 与当前 `tenant_key` |
| `/help` | 所有人（含未登记） | 查看当前角色可用的命令帮助与使用说明 |
| `/test` | 管理员 / 普通 / 限定 | 测试手机直连与飞书回复链路连通性 |
| `/status` | 管理员 / 普通 / 限定 | 管理员查看汇总统计与监听状态；普通与限定用户仅查看本人角色与当前可见条数 |
| `/sms [关键词]` | 管理员 / 普通 / 限定 | 管理员查询全部归档（可搜索/分页）；普通用户限近 15 分钟最新 5 条；限定用户限正则命中且近 15 分钟最新 5 条 |
| `/history [页码]` | 仅管理员 | 分页浏览全部本地归档历史短信 |
| `/detail 短信ID [内容页]` | 管理员 / 普通 / 限定 | 查看单条短信详情（支持长内容分页）；普通/限定用户仅可查看当前仍处于可见集合内的短信 |
| `/retry [短信ID]` | 管理员 / 普通 / 限定 | 重试自身查询或重新投递当前权限可见的指定短信 |
| `/send 号码 正文` | 仅管理员（需持有人开启） | 通过手机系统默认发信 SIM 直接提交短信，结果卡片返回任务 ID；失败或结果不确定不会自动重发 |
| `/sendstatus 任务ID` | 仅管理员（需持有人开启） | 查询指定手机短信发送任务的提交状态与分段系统回执 |
| `/delete 短信ID` | 仅管理员 | 删除本应用 Room 数据库中的短信副本（不删除系统收件箱原短信） |
| `/monitor on\|off` | 仅管理员 | 远程开关新短信监听（未选择 SIM 时会提示先在手机端选卡） |

</details>

---

<a id="security"></a>

## 🛡️ 安全边界、运行限制与验证状态

### 核心安全模型

- **零共享密钥与本机加密**：APK 不预置共享应用密钥；`App Secret`、Webhook 密钥与角色授权列表均由 Android Keystore（AES-GCM）在本机加密存储，并关闭云端备份与设备迁移。
- **沙箱边界透明**：短信本地副本保存在 Room 数据库中，依赖 Android 应用沙箱隔离，**未实现数据库整体加密**；本地删除仅操作应用副本，不修改系统收件箱。
- **高风险操作显式确认**：开启监听、切换连接模式、历史导入、群手动转发、删除本地副本与撤销用户授权均要求持有人阅读风险提示并二次确认；自动发信与模式切换默认保守停发。
- **服务端凭据定位声明**：飞书官方将 `App Secret` 定位为服务端凭据；本方案将持有人自管的 Android 手机视为可信执行端，仅适用于可信持有人自用或内部受控场景。详见 [SECURITY.md](SECURITY.md)。

<details>
<summary><strong>⚠️ 展开查看完整运行边界与 Android 系统限制</strong></summary>

- **后台与保活限制**：长期收信依赖系统清单广播 `SMS_RECEIVED` 与 WorkManager 持久化队列；前台服务提供可见通知状态，但**不保证进程永不被系统终止**。断网、Doze 模式与厂商省电策略会导致延迟。
- **重启、解锁与强行停止**：手机重启后监听开关与持久化队列保留，常驻通知需重新打开应用点击「恢复常驻通知」以符合 Android 14+ 前台服务限制；开机首次解锁前不处理短信，强行停止应用后必须由用户手动重新启动。
- **Android 17 验证码延迟**：Android 17（API 37）对部分 OTP 验证码短信的广播与查询引入最长 3 小时延迟，其他版本也可能对含 SMS Retriever hash 的短信作特殊处理，**不保证全部验证码实时转发**。
- **至少一次投递与限流**：HTTP 超时可能发生在飞书服务端已接收之后，因此重试具备 *at-least-once* 语义（可能出现重复，消息内携带唯一 ID）；应用内按实例串行节流，若同一机器人被多设备共用仍可能触发飞书限流。
- **单卡与历史去重边界**：部分厂商系统不保存 `date_sent` 或订阅 ID，历史收件箱手动导入与实时广播接收的同一条短信仍可能产生两条副本；不提供 MMS / RCS 客户端能力。
- **手机短信发送边界**：可选 `/send` 功能调用系统 `SmsManager`，可能产生运营商短信资费；任务表不持久化短信正文，元数据最多保留 30 天。
- **商店上架合规**：通过侧载或 ADB 可运行不代表满足 Google Play 的 SMS 权限及前台服务政策审核要求；本项目当前未提交 Google Play 审核。

</details>

### 验证现状与未覆盖实测项

| 状态 | 覆盖范围 |
| --- | --- |
| ✅ **已完成自动化与模拟器验证** | Debug 与 R8 混淆 Release APK 构建通过；JVM 单元测试全部通过（覆盖签名、URL 校验、脱敏、UTF-8/JSON 大小限制、错误分类、单卡订阅、角色权限、通知、心跳、Card 2.0 与直接发信策略）；Android Lint 0 错误；Android 设备测试源码编译通过；Android 16 模拟器已完成浅/深色、1.3x 字体缩放与横屏界面验收。 |
| ⏳ **尚未完成真机实测（不作宣称）** | 物理双卡真机长周期收信与换卡联调、真实组织通讯录手机端拉取验收、真实运营商 `/send` 扣费发信回归、多厂商省电与 API 29–37 全矩阵真机测试，以及正式签名与商店上架审核。 |

---

<a id="build"></a>

## 🛠️ 构建指南与代码结构

### 技术栈与仓库结构

- **技术栈**：Kotlin `2.1.20` · Jetpack Compose BOM `2025.06.01`（Material 3）· Room `2.7.2` · WorkManager `2.10.1` · OkHttp `4.12.0` · RE2/J `1.8` · Gradle Wrapper `8.13`（SHA-256 校验）
- **CI 与自动发版**：
  - [`.github/workflows/android.yml`](.github/workflows/android.yml)：在每次 `push` / `pull_request` 上自动运行 Gradle Wrapper 校验、密钥/二进制拦截、单元测试、Android Lint、Debug 与 Release R8 构建以及 AndroidTest 编译。
  - [`.github/workflows/release.yml`](.github/workflows/release.yml)：推送 `v*` 标签或手动触发 `workflow_dispatch` 时，自动验证并构建 APK 与 `SHA256SUMS.txt` 发布至 GitHub Releases。

```text
opensms/
├── app/src/main/java/io/github/openlever/opensms/
│   ├── core/       # 签名、URL 校验、过滤、脱敏、指纹去重与退避策略
│   ├── data/       # Room 数据库（v5）、短信仓库与 Keystore AES-GCM 设置存储
│   ├── network/    # 飞书 HTTPS 客户端、Card 2.0 构建与错误分类
│   ├── notify/     # 管理员新短信通知、每日心跳与发出前重验
│   ├── sms/        # 单卡广播接收、开机恢复、前台服务与可选 SmsManager 发送
│   ├── work/       # WorkManager 唯一串行队列、延迟唤醒与周期恢复
│   ├── access/     # 手机直连 WebSocket、事件确认、角色鉴权与命令回复
│   └── ui/         # Material 3 五页面（概览 / 短信 / 机器人 / 权限 / 设置）与 ViewModel
├── app/src/main/res/
│   ├── values/     # 英文默认文案、主题与配置
│   ├── values-zh/  # 简体中文国际化文案
│   └── mipmap*/    # Material You 自适应与单色主题图标资源
├── app/schemas/    # Room 数据库 1–5 版本 Schema 导出
├── scripts/        # 飞书 Protobuf 测试向量生成脚本
└── docs/images/    # README 界面预览截图
```

<details>
<summary><strong>🔧 展开查看本地构建 Debug / 签名 Release APK 与自动发版说明</strong></summary>

#### 环境要求

- JDK 17+
- Android SDK Platform `36.1`、Build Tools `36.1.0`
- 可访问 Google Maven / Maven Central 的网络

#### 构建 Debug APK（含单元测试与 Lint）

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
sdkmanager "platforms;android-36.1" "build-tools;36.1.0"

./gradlew testDebugUnitTest lintDebug assembleDebug
```

Windows 请使用 `gradlew.bat`。构建产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

#### 构建 Release APK（支持环境变量签名）

默认 `./gradlew assembleRelease` 输出未签名 APK。如需签名，可在 Android Studio 使用 *Generate Signed Bundle / APK*，或在本机安全环境中通过环境变量注入密钥库信息（**切勿将密码或 `.jks` 文件提交至仓库**）：

```sh
export OPENSMS_STORE_FILE=/absolute/path/release.jks
export OPENSMS_KEY_ALIAS=your-key-alias
# 请在本地安全环境中设置 OPENSMS_STORE_PASSWORD 与 OPENSMS_KEY_PASSWORD
./gradlew assembleRelease
```

#### 通过 GitHub Actions 自动发布 Release

推送符合语义化格式的标签（如 `git tag v1.7.0 && git push origin v1.7.0`）或在 Actions 页面手动运行 `Release` 工作流，即会自动运行校验、单元测试、Lint 与构建并发布 GitHub Release（附带 APK 与 `SHA256SUMS.txt`）。如需 CI 输出已签名的 Release APK，可在仓库 Secrets 中同时配置以下 4 项（未配置时自动回退为未签名 Release APK + Debug APK）：

- `OPENSMS_STORE_BASE64`（`.jks` 密钥库的 Base64 编码）
- `OPENSMS_STORE_PASSWORD`
- `OPENSMS_KEY_ALIAS`
- `OPENSMS_KEY_PASSWORD`

</details>

---

<a id="contributing"></a>

## 🤝 参与贡献与文档

- 英文文档见 [README.en.md](README.en.md)
- 变更记录见 [CHANGELOG.md](CHANGELOG.md)
- 贡献指南见 [CONTRIBUTING.md](CONTRIBUTING.md)
- 行为准则见 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)
- 安全策略与漏洞私密上报见 [SECURITY.md](SECURITY.md)
- 欢迎通过 [GitHub Issues](https://github.com/openlever/opensms/issues) 提交真机适配反馈或功能建议（请务必脱敏，**严禁**公开密钥、Webhook 或真实短信正文）。

---

<a id="star-history"></a>

## ⭐ Star History

如果 OpenSMS 对你有所帮助，欢迎点亮右上角 **Star** ⭐，让更多需要零服务端飞书短信桥接的开发者看到它！

<div align="center">

<a href="https://star-history.com/#openlever/opensms&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=openlever/opensms&type=Date&theme=dark" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=openlever/opensms&type=Date" />
    <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=openlever/opensms&type=Date" />
  </picture>
</a>

</div>

---

<a id="license"></a>

## 📄 开源协议

本项目基于 [MIT License](LICENSE) 开源。
