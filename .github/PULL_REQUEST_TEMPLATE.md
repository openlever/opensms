## Summary / 改动背景

<!-- Describe the problem, motivation, and linked issues (e.g., Closes #123). / 描述要解决的问题、需求背景或关联 Issue（如 Closes #123）。 -->

## Changes / 修改内容

<!-- List the modified modules, behavioral changes, and any migration notes. / 列出主要改动模块、行为变化及迁移说明。 -->

## Verification / 验证结果

- [ ] `./gradlew testDebugUnitTest` passes / 单元测试通过
- [ ] `./gradlew lintDebug` passes with zero new errors / Android Lint 无新增错误
- [ ] `./gradlew assembleDebug assembleRelease` succeeds / Debug 与 Release 构建通过
- [ ] If UI strings were added or changed, updated both `app/src/main/res/values/strings.xml` and `app/src/main/res/values-zh/strings.xml` / 若涉及界面文案，已同步更新中英双语 `strings.xml`
- [ ] If UI changed, checked both light/dark themes, EN/ZH locales, and `1.3x` font scale / 若涉及 UI 改动，已检查浅/深色主题、中英文与 `1.3x` 字体缩放

## Security & Privacy Checklist / 安全与隐私核对

- [ ] No secrets, tokens, webhooks, `.jks`/`.keystore` files, or real SMS/contact data committed / 未提交任何密钥、Token、Webhook、`.jks`/`.keystore` 或真实个人短信/通讯录数据
- [ ] Existing RBAC authorization, digit masking, and two-step confirmation boundaries remain intact / 未削弱既有权限校验、脱敏策略或二次确认边界
