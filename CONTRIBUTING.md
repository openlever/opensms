# Contributing to OpenSMS / 参与贡献

Thank you for contributing to **OpenSMS**! Please review our [Code of Conduct](CODE_OF_CONDUCT.md) and the guidelines below before opening a Pull Request.  
感谢你对 **OpenSMS** 的关注与贡献！提交 Pull Request 前请先阅读 [行为准则](CODE_OF_CONDUCT.md) 与以下开发规范。

## Prerequisites / 开发环境要求

- **JDK 17+** (CI uses Temurin JDK 17 / CI 使用 Temurin JDK 17)
- **Android SDK**: Platform `36.1`, Build Tools `36.1.0`
- **Gradle**: Use the bundled Gradle Wrapper `8.13` (SHA-256 validated; no global Gradle install required / 使用仓库内置 Gradle Wrapper `8.13`，无需全局安装)

## Local Build & Verification / 本地构建与验证

Before opening a Pull Request, make sure all checks pass locally:  
在提交 Pull Request 前，请确保以下命令全部通过：

```sh
# 1. Run JVM unit tests, Android Lint, and build Debug APK
./gradlew testDebugUnitTest lintDebug assembleDebug

# 2. Verify R8-minified Release build
./gradlew assembleRelease

# 3. If a device or emulator is attached, run instrumented tests
./gradlew connectedDebugAndroidTest
```

If signing a Release APK locally, inject credentials via `OPENSMS_STORE_FILE`, `OPENSMS_STORE_PASSWORD`, `OPENSMS_KEY_ALIAS`, and `OPENSMS_KEY_PASSWORD` environment variables—never commit keystores or passwords.  
如需本地签名 Release APK，请仅通过 `OPENSMS_STORE_FILE`、`OPENSMS_STORE_PASSWORD`、`OPENSMS_KEY_ALIAS`、`OPENSMS_KEY_PASSWORD` 环境变量注入，切勿提交密钥库或密码。

## Development Guidelines / 开发规范

- **Pure Native Android / 纯原生实现**: UI is built with Kotlin + Jetpack Compose + Material 3 (`io.github.openlever.opensms`). Do not introduce WebView.  
  UI 采用 Kotlin + Jetpack Compose + Material 3，不引入 WebView。
- **Internationalization (i18n) — Required / 中英双语国际化规范（必遵）**:
  - **Every user-facing UI string MUST be added to both `app/src/main/res/values/strings.xml` (English default) and `app/src/main/res/values-zh/strings.xml` (Simplified Chinese).**  
    **所有面向用户的 UI 文案必须同步添加到 `app/src/main/res/values/strings.xml`（英文默认）与 `app/src/main/res/values-zh/strings.xml`（简体中文）。**
  - Never hardcode user-facing literals directly in Compose composables or ViewModels; resolve them via `stringResource(...)` / string resource IDs, and verify UI changes in both English and Chinese locales.  
    禁止在 Compose 页面或 ViewModel 中硬编码面向用户的展示文案，请通过资源 ID 引用，并在英文与中文语言下分别核对布局效果。
- **Compact UI & Accessibility / 界面紧凑与无障碍**: Keep low-scroll-depth operational layouts, pair every status with clear icons and text (never color alone), and satisfy `48dp` minimum touch targets, light/dark themes, and `1.3x` system font scaling.  
  保持低滚动深度的运维布局，所有状态均配合图标与清晰文案（不单靠颜色区分），满足 `48dp` 最小触控区域、浅/深色主题与 `1.3x` 系统字体缩放。
- **Database Migrations / 数据库变更**: Whenever Room entities or schemas change, increment the database version, provide an explicit `Migration`, export the updated schema JSON into `app/schemas/`, and add/update `DatabaseMigrationTest`.  
  修改 Room 实体或表结构时，必须递增数据库版本号、提供显式 `Migration`、导出新的 Schema JSON 到 `app/schemas/` 并补充 `DatabaseMigrationTest`。
- **Security Red Lines / 安全红线**:
  - Never commit real secrets, tokens, webhooks, `.jks`/`.keystore` files, or real personal SMS/contact data to code, tests, or screenshots.  
    严禁将任何真实密钥、Token、Webhook、`.jks`/`.keystore` 或真实个人短信/通讯录数据提交到代码、测试或截图。
  - Preserve explicit two-step confirmation dialogs for high-risk actions (enabling monitoring, switching connection mode, inbox import, manual group forward, deleting local copies, revoking user grants).  
    高风险操作（开启监听、切换模式、历史导入、群手动转发、删除副本、撤销授权）必须保留清晰的二次确认。
- **Testing / 测试要求**: Any change touching HMAC signing, URL validation, filtering/masking, RBAC authorization, queue scheduling, i18n language selection, or SMS send/receive policies must include corresponding unit tests.  
  涉及协议签名、URL 校验、过滤/脱敏、权限鉴权、队列调度、语言切换或短信收发策略的改动，必须同步补充对应的单元测试。

## Submitting a Pull Request / 提交 PR

1. Fork `openlever/opensms` and branch off `main` (do not force-push directly to `main`).  
   Fork `openlever/opensms` 并从 `main` 创建功能或修复分支（请勿直接向 `main` 强推）。
2. Keep commits focused and well-scoped by module.  
   按模块拆分清晰、职责单一的提交。
3. Fill out the PR template with context, implementation summary, verification results, and compatibility impact.  
   按 PR 模板说明改动背景、实现思路、验证方式与兼容性影响。
4. Ensure `CI Gate` passes (Gradle Wrapper verification, secret/binary guard, Android Lint, and JVM unit tests; docs-only PRs automatically skip heavy Android builds).  
   所有 PR 均须通过 `CI Gate`（包含 Gradle Wrapper 校验、密钥/二进制拦截、Android Lint 与 JVM 单元测试；纯文档改动将自动跳过耗时构建以节约 CI 资源）。
