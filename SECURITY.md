# Security Policy / 安全策略

## Supported Versions / 受支持版本

Security fixes are provided for the latest release line and `main` branch only.  
仅对当前最新主分支与最新发布版本提供安全修复：

| Version | Supported |
| --- | :---: |
| `1.7.x` / `main` | ✅ |
| `< 1.7.0` | ❌ |

## Threat Model & Boundaries / 威胁模型与安全边界

**OpenSMS** is designed for **trusted device owners** running on self-owned or internally controlled Android devices (`io.github.openlever.opensms`).  
**OpenSMS** 面向**可信手机持有人**在自有或受控 Android 设备上部署：

- **Credential Storage / 凭据存储**: Feishu / Lark `App Secret`, Group Webhook URL & signing secret, and user role allowlists are encrypted on-device with Android Keystore (AES-GCM); cloud backup and device-to-device transfer are disabled via `AndroidManifest.xml` and `data_extraction_rules.xml`.  
  飞书 `App Secret`、群 Webhook 地址与签名密钥、以及飞书用户授权列表均使用 Android Keystore（AES-GCM）在本机加密保存，且已通过 `AndroidManifest.xml` 与 `data_extraction_rules.xml` 关闭云端备份与设备迁移。
- **Zero Bundled Secrets / 零预置密钥**: Neither the APK nor the repository contains any shared app secret or preconfigured user grants. Release signing secrets (`OPENSMS_STORE_*` / `OPENSMS_KEY_*`) are supplied only via local environment variables or GitHub Actions repository secrets and are never committed.  
  APK 与仓库中不包含任何共享应用密钥或默认授权用户；发布签名凭据（`OPENSMS_STORE_*` / `OPENSMS_KEY_*`）仅通过本地环境变量或 GitHub Secrets 注入，严禁提交至仓库。
- **Local SMS Archive / 本地短信归档**: Archived SMS copies live in an app-private Room database protected by the Android app sandbox (**full-database encryption is not implemented**); a rooted or compromised device may read the local database.  
  短信副本保存在应用私有的 Room 数据库中，依赖 Android 应用沙箱保护，**未做数据库整体加密**；在已 root 或失陷的设备上本地数据库可能被读取。
- **Network Transport / 网络传输**: `network_security_config.xml` blocks cleartext HTTP and trusts system CAs only; official Feishu / Lark endpoint allowlists (`open.feishu.cn` / `accounts.feishu.cn` for Feishu CN and `open.larksuite.com` / `accounts.larksuite.com` for Lark Global, plus region-locked WebSocket host suffix validation and official Webhook host allowlists) are enforced in Kotlin URL validation.  
  通过 `network_security_config.xml` 强制禁用明文 HTTP 且仅信任系统 CA；飞书 / Lark 官方域名白名单（应用长连接严格区分中国版 `open.feishu.cn` / `accounts.feishu.cn` 与国际版 `open.larksuite.com` / `accounts.larksuite.com`，并校验 WebSocket 区域域名后缀；群 Webhook 限制为 `open.feishu.cn` 与 `open.larksuite.com`）由 Kotlin 校验层强制执行。
- **Remote Send & Live RBAC / 远程发信与权限边界**: Admin `/send` is disabled by default and requires explicit owner activation plus `SEND_SMS`; every query, detail, and retry re-validates the latest role, 15-minute window, and RE2 regex before execution.  
  管理员 `/send` 功能默认关闭，需持有人显式开启并授予 `SEND_SMS`；所有角色查询、详情与重试请求均在执行前实时重新校验最新权限、时间窗口与 RE2 正则。

## Reporting a Vulnerability / 漏洞私密上报

If you discover an authorization bypass, secret leak, command injection, SSRF / URL validation bypass, or on-device encryption flaw, **please do not disclose exploit details in a public GitHub Issue**.  
如发现鉴权绕过、密钥泄露、命令注入、SSRF/URL 校验绕过或本地加密缺陷，**请勿在公开 Issue 中披露利用细节**。

Please report privately via:  
请通过以下方式私下反馈：

1. Open a private advisory via GitHub [Private Vulnerability Reporting](https://github.com/openlever/opensms/security/advisories/new)  
   使用 GitHub [Private Vulnerability Reporting](https://github.com/openlever/opensms/security/advisories/new) 提交安全通告；
2. Include the affected OpenSMS version, Android API level, reproduction steps, and **redacted** logs (**never** attach real `App Secret`, `Webhook URL`, `tenant_access_token`, or real SMS content).  
   附上受影响版本、Android API 版本、复现步骤与脱敏日志（**切勿附带真实 `App Secret`、`Webhook URL`、`tenant_access_token` 或真实短信正文**）。

Maintainers will triage and coordinate a fix as promptly as possible.  
维护者将在确认后尽快评估并发布修复版本。
