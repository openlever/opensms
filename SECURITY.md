# Security Policy

## Supported Versions

仅对当前最新主分支与最新发布版本提供安全修复：

| Version | Supported |
| --- | :---: |
| `1.6.x` / `main` | ✅ |
| `< 1.6.0` | ❌ |

## Threat Model & Boundaries

「短信桥（SMS Bridge）」面向**可信手机持有人**在自有或受控 Android 设备上部署：

- **凭据存储**：飞书 `App Secret`、群 Webhook 地址与签名密钥、以及飞书用户授权列表均使用 Android Keystore（AES-GCM）在本机加密保存，且已通过 `AndroidManifest.xml` 与 `data_extraction_rules.xml` 关闭云端备份与设备迁移。
- **零预置密钥**：APK 与仓库中不包含任何共享应用密钥或默认授权用户。
- **本地短信归档**：短信副本保存在应用私有的 Room 数据库中，依赖 Android 应用沙箱保护，**未做数据库整体加密**；在已 root 或失陷的设备上本地数据库可能被读取。
- **网络传输**：通过 `network_security_config.xml` 强制禁用明文 HTTP，仅允许向飞书 / Lark 官方 HTTPS 域名与长连接端点通信。
- **远程发信与权限边界**：管理员 `/send` 功能默认关闭，需持有人显式开启并授予 `SEND_SMS`；所有角色查询、详情与重试请求均在执行前实时重新校验最新权限、时间窗口与 RE2 正则。

## Reporting a Vulnerability

如发现鉴权绕过、密钥泄露、命令注入、SSRF/URL 校验绕过或本地加密缺陷，**请勿在公开 Issue 中披露利用细节**。

请通过以下方式私下反馈：

1. 使用 GitHub [Private Vulnerability Reporting](https://github.com/openlever/get_sms/security/advisories/new) 提交安全通告；
2. 附上受影响版本、Android API 版本、复现步骤与脱敏日志（**切勿附带真实 `App Secret`、`Webhook URL`、`tenant_access_token` 或真实短信正文**）。

维护者将在确认后尽快评估并发布修复版本。
