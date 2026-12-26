# Contributing to SMS Bridge

感谢你对「短信桥（SMS Bridge）」的关注与贡献！

## 开发环境要求

- **JDK 17+**（CI 使用 Temurin JDK 17）
- **Android SDK**：Platform `36.1`、Build Tools `36.1.0`
- **Gradle**：使用仓库内置的 Gradle Wrapper `8.13`（带 SHA-256 校验，无需全局安装 Gradle）

## 本地构建与验证

在提交 Pull Request 前，请确保以下命令全部通过：

```sh
# 1. 运行 JVM 单元测试、Android Lint 并构建 Debug APK
./gradlew testDebugUnitTest lintDebug assembleDebug

# 2. 验证 Release 混淆（R8）构建
./gradlew assembleRelease

# 3. 如有真机或模拟器，可运行设备集成测试
./gradlew connectedDebugAndroidTest
```

## 开发规范

- **纯原生实现**：UI 采用 Kotlin + Jetpack Compose + Material 3，不引入 WebView。
- **界面紧凑与无障碍**：保持低滚动深度的运维布局，所有状态均配合图标与清晰中文文案（不单靠颜色区分），满足 `48dp` 最小触控区域与系统字体缩放（`1.3x`）。
- **数据库变更**：修改 Room 实体或表结构时，必须递增数据库版本号、提供显式 `Migration`、导出新的 Schema JSON 到 `app/schemas/` 并补充 `DatabaseMigrationTest`。
- **安全红线**：
  - 严禁将任何真实密钥、Token、Webhook、`.jks`/`.keystore` 或真实个人短信/通讯录数据提交到代码、测试或截图；
  - 高风险操作（开启监听、切换模式、历史导入、删除副本、撤销授权）必须保留清晰的二次确认。
- **测试要求**：涉及协议签名、URL 校验、过滤/脱敏、权限鉴权、队列调度或短信收发策略的改动，必须同步补充对应的单元测试。

## 提交 PR

1. Fork 本仓库并从 `main` 创建功能或修复分支（请勿直接向 `main` 强推）；
2. 按模块拆分清晰、职责单一的提交；
3. 按 PR 模板说明改动背景、实现思路、验证方式与兼容性影响；
4. 所有 PR 均须通过 `CI Gate`（包含 Gradle Wrapper 校验、密钥/二进制拦截、Android Lint 与 JVM 单元测试；纯文档改动将自动跳过耗时构建以节约 CI 资源）。
