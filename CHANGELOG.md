# Changelog

本文件记录 **OpenSMS** 各版本的关键功能与兼容性变更。  
This file documents notable features and compatibility changes across **OpenSMS** releases.

## [Unreleased]

## [1.7.0] - 2026-12-27

### Added
- **飞书中国版 / Lark 国际版服务区域切换**：应用机器人长连接原生支持 `Feishu CN`（`open.feishu.cn` / `accounts.feishu.cn`）与 `Lark Global`（`open.larksuite.com` / `accounts.larksuite.com`）区域切换，并在 WebSocket 握手校验中强制核验区域域名后缀；切换区域视为应用身份变更，自动清空旧授权与凭证缓存。
- **机器人回复与卡片语言切换**：在「设置 → 监听与规则」新增独立机器人消息语言开关（`中文` / `English`），覆盖全部私聊命令回复、管理员新短信推送、每日心跳汇报、远程发信回执与群 Webhook Card 2.0 卡片。
- **完整中英双语国际化**：新增英文默认资源（`res/values/strings.xml`）与简体中文资源（`res/values-zh/strings.xml`），支持应用内一键切换「跟随系统 / 中文 / English」并集成 Android 13+ 系统级应用语言偏好。
- **Material You 自适应与单色主题启动图标**，适配现代 Android 桌面动态取色与图标形状，同步新增深色主题启动页配置与透明镂空状态栏图标。
- **标签触发的 GitHub Releases 自动发版工作流**（[`.github/workflows/release.yml`](.github/workflows/release.yml)），自动运行单元测试、Android Lint、Debug/Release APK 构建（支持可选 `OPENSMS_STORE_*` / `OPENSMS_KEY_*` 密钥签名，未配置时自动回退为未签名 Release + Debug APK）并生成 `SHA256SUMS.txt` 校验和。
- 全量英文文档（[`README.en.md`](README.en.md)）、开源行为准则（[`CODE_OF_CONDUCT.md`](CODE_OF_CONDUCT.md)）以及中英双语 Issue / PR 模板。

### Changed
- 项目正式更名为 **OpenSMS**，同步迁移仓库地址至 `openlever/opensms`、Android 包名与 `applicationId` 至 `io.github.openlever.opensms`，并将 Release 签名环境变量统一更名为 `OPENSMS_*`。
- 加固 GitHub Actions CI 防滥用与供应链安全（[`.github/workflows/android.yml`](.github/workflows/android.yml)）：启用 Gradle Wrapper 校验和验证、敏感文件/硬编码 Webhook 拦截、路径过滤、草稿 PR 跳过、并发取消、严格超时与最小权限收敛。
- 全面重构 Material 3 界面布局与视觉层次，解决各页面卡片堆叠导致的超长纵向滚动问题：
  - 新增上下文 `TopAppBar` 与自适应布局（宽屏/横屏自动切换左侧 `NavigationRail` 及双列概览）。
  - 「机器人」页改为分段切换与顶置直连服务控制卡，密钥框内置显隐开关，详细配置步骤收口至底部指南 Sheet。
  - 「权限」页移除重复的连接面板，拆分为「用户授权」与「通知与发信」双分段，私聊命令表与新增/编辑表单改用 `ModalBottomSheet`。
  - 「设置」页拆分为「监听与规则」与「权限与后台」双分段，SIM 选择压缩为单行高亮条目，过滤规则采用双列输入。
  - 「短信」页提升列表信息密度，详情弹窗升级为 `ModalBottomSheet` 并固定底部操作栏。
- 整理开源仓库规范：新增 MIT `LICENSE`、`SECURITY.md`、`CONTRIBUTING.md`、Dependabot 与新版双语 `README.md` / `README.en.md`。

### Removed
- 移除内部开发过程文档、调试包校验记录与已废弃的 v1.1 `bridge/` 参考目录。

## [1.6.0] - 2026-11-26

### Added
- 支持按 Android 系统订阅 ID 指定单张已启用实体 SIM 或 eSIM 监听新短信，忽略其他卡槽及无法确认来源的短信。
- 设置页新增 SIM 列表授权读取与单卡切换能力；未选卡时远程 `/monitor on` 返回选卡引导。

### Changed
- 从旧版本升级至 `1.6.0` 后短信监听默认暂停，需重新选择监听 SIM 后开启；既有短信归档、队列、机器人凭据与用户授权全部保留。

## [1.5.1] - 2026-10-23

### Changed
- 管理员远程发送手机短信简化为单条 `/send 号码 正文` 直接提交（需持有人预先开启开关并授予 `SEND_SMS`），结果卡片返回任务 ID 并支持 `/sendstatus 任务ID` 查询分段回执。
- 移除 `/confirm`、`/cancel` 两步确认命令；数据库升级至 v5 时自动结束旧版未确认发送草稿，避免升级后自动误发。

## [1.5.0] - 2026-10-23

### Added
- 长连接模式默认向所有已启用管理员私聊推送新短信，并新增可配置时间的每日心跳汇报（默认 `09:00`，按本机本地日期去重，不含短信正文）。
- 全部飞书私聊回复、管理员通知与群汇报统一升级为 Card 2.0 纯文本组件，统一脱敏并限制序列化大小。
- 新增可选的管理员远程发手机短信能力（Room 数据库 v4 新增 `bot_notices` 与 `sms_outbox` 表）。

## [1.4.0] - 2026-10-23

### Added
- 在「机器人」页显式支持「应用机器人长连接」与「群自定义机器人 Webhook」双模式互斥切换。
- 切换模式时安全等待在途群请求完成、归档旧待发队列并暂停自动发送，两套连接凭据与角色配置分别保留。

## [1.3.0] - 2026-10-22

### Added
- 新增可选的飞书组织通讯录分页选人能力（仅内存按页读取部门、姓名与 `open_id`，明确保存后才生效），继续保留无需通讯录权限的 `/whoami` 与手动登记。

## [1.2.0] - 2026-10-22

### Added
- 实现无服务器手机端原生飞书应用机器人长连接（OkHttp WebSocket + Protobuf 分片合包、心跳、断线重连与私聊回复失败重试）。

## [1.1.0] - 2026-10-22

### Added
- 新增飞书三类角色（管理员 / 普通用户 / 限定用户 RE2 正则）权限控制、15 分钟最新 5 条可见窗口、命令幂等回执与私聊命令集。

## [1.0.0] - 2026-10-22

### Added
- 首个原生 Android 10+（Kotlin + Jetpack Compose Material 3）版本：本地 Room 短信归档、搜索与历史导入、群自定义机器人 Webhook 转发、HMAC 签名、数字脱敏、内容过滤、WorkManager 持久化重试队列与 Android Keystore 加密存储。
