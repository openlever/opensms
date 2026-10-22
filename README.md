# 短信桥 · SMS Bridge

Android 原生短信归档与飞书应用机器人权限查询应用，Kotlin / Compose Material 3。最低 Android 10（API 29），compileSdk 36.1 / targetSdk 36。官方资料、适配边界与设计说明见 [docs](docs/README.md)。

当前版本 **1.5.0** 默认向已启用管理员私聊推送新短信，并在手机本地时间09:00发送每日心跳（可在 APK「权限」页修改或关闭）。飞书消息统一为 Card 2.0。支持手机持有人授权后，由管理员通过预览和确认命令发送手机短信。保留长连接与群 Webhook 两种方式、组织通讯录选人和三类角色权限。管理员可分页查询全部历史；普通用户只可查询最近15分钟最新5条；限定用户只可查询管理员正则命中的最近15分钟最新5条。三个角色均可测试连通性与重试当前可见短信。未登记用户默认拒绝。

需要飞书企业自建应用机器人。见 [最小权限清单及角色表](docs/feishu-permissions.md)、[手机直连说明](docs/feishu-direct.md)、[通讯录权限与接入](docs/feishu-contacts.md)、[双连接方式说明](docs/connection-modes.md)、[1.5新功能](docs/notifications-1.5.md)、[1.5验证记录](docs/verification-1.5.md)。默认长连接通过私聊通知管理员及返回查询结果；群 Webhook 只做单向群汇报，不提供角色私聊命令。两种方式互斥运行，连接信息分别保存。

## 功能

- 系统短信广播接收，合并长短信、按发送者/正文/时间/订阅去重。
- 长连接默认向所有已启用管理员通知新短信；持久队列、去重、重试前重新授权。普通与限定用户不主动推送。
- 每日可配置时间的管理员心跳，按手机本地日期去重，恢复后仅补报当天一次，不包含短信正文。
- 全部飞书回复、通知与群汇报采用 Card 2.0，短信使用纯文本组件，统一脱敏并限制序列化大小。
- 可选管理员手机短信发送：`/send 号码 正文` → `/confirm 确认码`，支持取消、状态和分段系统回执；默认关闭，需 SEND_SMS 和系统默认短信SIM。
- Room 本地归档，搜索、已读状态、发送状态、详情与本地副本删除。
- 飞书 / Lark 群自定义机器人 Webhook，支持签名、关键词前缀、设备标签、连接测试。
- 持久发送队列，断网恢复、限流处理、最多 8 次自动尝试、逐条人工重试、开机及升级恢复。
- 发送者与正文包含过滤，默认对独立 4–8 位数字串脱敏；本地仍保存原文。
- 用户开启的常驻监听通知，Android 13 通知授权、Android 14 前台服务类型适配。
- 历史收件箱最近 1000 条导入，只归档；列表每次显示搜索结果最近 500 条。
- 浅色 / 深色主题，Android 12+ 动态取色，五个原生页面。
- 飞书用户角色、标题/正文 RE2 正则、15分钟与最新5条约束，详情和重试均重新授权；新增第5个「权限」页面。
- 可选组织通讯录选人，使用同一应用的 open_id；只在内存按页加载姓名和ID，明确保存后才授权。保留无需通讯录权限的 `/whoami` 和手动添加。
- 明确的长连接 / 群 Webhook 切换，停止旧通道、归档旧队列并暂停新通道自动发送；等待当前群请求结束时不会阻塞新短信本地归档。
- App Secret 在本机手动配置，与用户授权列表一起使用 Keystore 加密。更换应用或租户会清空旧授权。
- 原生 WebSocket 心跳、分片合包、断线重连；私聊回复失败自动重试，重新核对权限并生成结果。

## 构建 APK

需要 JDK 17、Android SDK Platform 36.1、Build Tools 36.1.0 与可访问 Google Maven / Maven Central 的网络。Android Studio 打开当前目录并安装提示的 SDK，或命令行：

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
sdkmanager "platforms;android-36.1" "build-tools;36.1.0"
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Gradle Wrapper 固定 8.13 并校验发行包 SHA-256。Debug APK：`app/build/outputs/apk/debug/app-debug.apk`。Windows 使用 `gradlew.bat`。

Release：`./gradlew assembleRelease`。默认输出未签名 APK；可在 Android Studio 中使用 Generate Signed Bundle / APK，或配置以下环境变量后构建，密码不要写入仓库：

```sh
export SMS_BRIDGE_STORE_FILE=/absolute/path/release.jks
export SMS_BRIDGE_KEY_ALIAS=your-key-alias
# 在本机安全环境配置 SMS_BRIDGE_STORE_PASSWORD 和 SMS_BRIDGE_KEY_PASSWORD
./gradlew assembleRelease
```

## 安装与配置

**应用机器人长连接（默认）**：

1. 在飞书开放平台创建企业自建应用并开启机器人能力。申请应用身份权限 `im:message.p2p_msg:readonly`、`im:message:send_as_bot`，将用户加入应用可用范围。
2. 在 APK「机器人」页选择长连接，填 App ID / App Secret，tenant_key 首次可留空，保存后点击「开启飞书直连」。在飞书后台选择「使用长连接接收事件」，订阅 `im.message.receive_v1`，创建版本并发布。如果后台提示没有检测到连接，保持手机直连开启再保存。
3. 用飞书私聊机器人 `/whoami`，将返回的 tenant_key 填回 APK 保存。绑定或更换租户会清空旧授权。
4. 在 APK「权限」页选择「从组织通讯录选择用户」，或手动添加 `/whoami` 返回的 open_id。通讯录功能额外申请 `contact:contact.base:readonly`、`contact:user.base:readonly`、`contact:department.base:readonly` 并审批通讯录数据范围；人员列表字段受控时还需 `contact:user.employee_id:readonly`，详情见[说明](docs/feishu-contacts.md)。选择用户后明确保存角色及限定用户正则，然后恢复连接。没有预置用户；未授权账号只可使用 `/whoami`、`/help`。
5. 在「概览」同意并开启短信监听，授予所需短信权限；各角色私聊 `/test`、`/sms`。管理员可 `/history` 分页查看历史；所有已授权用户可 `/retry [短信ID]`。历史导入只归档，不主动发送。
6. 在「权限」页调整管理员通知和每日心跳时间。需要管理员发手机短信时，由持有人开启对应开关并授权；管理员私聊 `/send 手机号码 正文`，检查卡片预览后在两分钟内 `/confirm 确认码`。可用 `/cancel` 取消、`/sendstatus` 查询状态。失败或结果不确定不会自动重发手机短信。

**从 1.1 / 1.2 / 1.3 / 1.4 升级**：安装新版后原短信与授权保留；1.1需填写真实 App Secret 并手动开启直连，1.2/1.3/1.4可沿用直连配置；原群方式也保留，不强制切换。升级默认启用管理员通知和09:00心跳，发手机短信保持关闭。旧服务地址及配对令牌不会当作应用密钥，不再需要部署 `bridge/`。

本版面向可信手机持有人自用；官方将应用密钥认证定位为服务端能力，此方案由手机承担可信端。APK 内不预装共享应用密钥。详细边界见 [直连说明](docs/feishu-direct.md)。

**群自定义机器人 Webhook**：在「机器人」页选择此方式并确认群内成员可见汇报内容。切换后先暂停自动发送，再按以下步骤配置。

1. 安装 APK，首次启动后进入「机器人」。在目标飞书群添加「自定义机器人」，粘贴该群的 Webhook；如启用签名，填入对应密钥。保存并点击连接测试。
2. 机器人启用了关键词校验时，把关键词填在消息前缀中。手机开启自动校准时间，避免签名过期。
3. 在「设置」保存脱敏与过滤规则并开启「群 Webhook 自动汇报」；在「概览」同意并开启监听，授予接收短信及通知权限。
4. 按手机厂商需要允许自启动和后台运行，检查系统电池优化。收到普通新短信后，在「短信」核对送达状态和错误原因。
5. 历史导入会单独请求 READ_SMS，导入后不会自动发送。手动发送某条历史/过滤/失败记录时，会明确确认群组转发，使用当前脱敏配置并忽略过滤条件。

`RECEIVE_SMS` / `READ_SMS` 属于 hard restricted 权限，部分安装器不会允许普通侧载应用获得。自有测试设备可使用支持受限权限白名单的 ADB 安装器，例如：

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
# 仍需在应用内完成运行时授权。若设备策略禁止授予，需采用允许该用途的安装/企业管理方式。
```

不使用 `adb install --restrict-permissions`；该选项会禁用安装时的受限权限白名单。不能用普通授权弹窗绕过安装器或企业策略。

## 运行边界

- 长期接收依靠清单短信广播与持久化任务。前台服务提供可见状态，不保证进程永不被系统终止；断网、Doze、厂商省电会延迟发送。
- 手机直连时，命令与失败重试在本机处理，每次重新检查当前授权；命令五分钟后失效，自动尝试最多八次，可重新发送 `/retry`。飞书 uuid 减少一小时内相同请求的重复回复；已开始的网络发送无法保证撤回。
- 重启后监听开关和队列保留；常驻通知通过重新进入应用并点击「恢复常驻监听通知」开启。强行停止后必须手动启动应用。开机首次解锁前不处理短信，期间未收到的短信可手动导入。
- Android 17 对部分 OTP 短信的广播/查询增加三小时延迟；其他版本也可能对含 SMS Retriever hash 的短信特殊处理。不保证全部验证码实时转发，详见 [Android 文档](docs/android.md)。
- 本应用归档与删除操作管理自己的短信副本。1.5可选的管理员发送功能使用系统 SmsManager 发短信，可能产生费用；不删除或更改系统收件箱，也不提供 MMS / RCS 客户端。
- 历史导入优先用系统 date_sent 与实时 PDU 时间对齐去重；部分厂商不保存发送时间或订阅 ID 时，历史导入与实时接收的同一条短信仍可能出现两个副本。
- 自动转发关闭时队列暂停；暂停期间收到的新短信仅归档，恢复后不会自动补发这些归档记录。已开始的网络请求可能继续完成。
- 更换机器人后旧目标的待发项会失败，防止自动发送到新群；逐条人工确认后才能重新排队。
- 超时可能发生在飞书已接收后，重试具有至少一次语义，可能重复，汇报包含消息 ID。机器人限流为应用实例内串行节流；同一机器人被其他设备/服务共用时仍可能限流。
- 凭据用 Android Keystore 的 AES-GCM 加密，关闭云端备份/设备迁移；短信数据库由应用沙箱保护，未做数据库整体加密。不要将群 Webhook 放进源码或提交记录。
- 上架 Google Play 需要满足 SMS 权限和前台服务用途审核，侧载可运行不代表审核通过。

## 代码结构

```text
app/src/main/java/io/github/smsbridge/
  core/       签名、URL 校验、过滤、脱敏、去重和退避
  data/       Room 数据库、短信仓库、Keystore 设置存储
  network/    飞书 HTTPS、Card 2.0 与错误分类
  notify/     管理员通知、每日心跳与发出前授权
  sms/        短信广播、开机恢复、前台服务与可选短信发送
  work/       唯一串行队列、延迟重试唤醒、周期恢复
  access/     手机直连、事件确认、角色授权与命令回复
  ui/         Material 3 五个页面与 ViewModel
docs/         官方文档笔记、设计、测试计划与验证记录
```

单元测试覆盖协议签名、地址限制、脱敏、UTF-8/JSON 大小、HTTP 与业务错误，以及管理员通知、心跳、卡片和手机短信确认。Android 设备测试覆盖 Room 去重、并发认领、迁移和中断恢复。执行方式及真机兼容验收见 [测试计划](docs/testing.md)，当前版本验证见 [v1.5 记录](docs/verification-1.5.md)，接入状态与剩余任务见 [项目状态](docs/status.md)。

1.5 在「机器人」页选择连接方式，在「权限」页管理角色、通讯录选人、管理员通知、心跳时间和手机短信发送授权；`bridge/` 仅保留 1.1 的可选服务端参考。Webhook 安装步骤适用于明确选择的群汇报方式。权限限制作用于机器人通道；手机本地控制台供可信持有人使用，已发出的飞书消息不会自动撤回。
