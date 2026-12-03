<!--
You may write in English or Chinese. Complete Summary and Verification for every PR. Remove sections and checklist items that do not apply.
正文可用英文或中文填写。每个 PR 请填写「变更摘要」和「验证结果」，并删除不适用的章节和检查项。
-->

## Summary（变更摘要）

<!-- Describe the problem or goal, the main changes, and their impact on users or maintainers.
说明要解决的问题或目标、主要变更，以及对用户或维护者的影响。 -->

## Scope and references（影响范围与关联事项）

<!-- List the affected modules or components. Use `Closes #123` when this PR fully resolves an issue and `Refs #123` for related issues. Link relevant designs or decisions when available.
列出受影响的模块或组件。本 PR 完整解决某个 Issue 时使用 `Closes #123`，仅关联时使用 `Refs #123`。如有相关设计或决策记录，请附链接。

For third-party code, dependencies, data, or services, record the purpose, source, and license. Note relevant changes to versions or APK size.
涉及第三方代码、依赖、数据或服务时，请说明用途、来源和许可证，并记录相关版本或 APK 体积变化。 -->

## Verification（验证结果）

<!-- Record each applicable check as Pass, Fail, or Not run. Include commands or CI run links where useful, and explain any failures or skipped checks.
将相关检查标记为「通过」「失败」或「未执行」。按需附上命令或 CI 运行链接，并说明失败或未执行的原因。

For bug fixes, include reproduction steps and expected behavior. For UI changes, attach screenshots or a recording where useful.
修复缺陷时，请提供复现步骤和预期行为。涉及界面时，按需附上截图或录屏。

For runtime changes, record results separately for each affected mode: Standard Mock, Xposed, or Native + Xposed. Identify physical devices or emulators, Android and ROM versions, and the framework version when applicable. Include the detector check ID and result if used.
运行时变更请按受影响的模式分别记录标准 Mock、Xposed 或 Native + Xposed 的结果，注明真机或模拟器、Android 和 ROM 版本，适用时注明框架版本。使用 detector 时请附检查编号和结果。 -->

| Check or scenario（检查或场景） | Environment（验证环境） | Result and evidence（结果与证据） |
| --- | --- | --- |
| | | |

## Compatibility, risks, and rollback（兼容性、风险与回退）

<!-- Describe compatibility risks, mitigation, and how to roll back. Where relevant, cover upgrade and downgrade behavior, configuration or data migrations, IPC, permissions, Xposed scopes, and default settings for experimental features.
说明兼容性风险、缓解措施和回退方式。按需涵盖升级与降级行为、配置或数据迁移、IPC、权限、Xposed 作用域，以及实验功能的默认设置。 -->

## Submission checklist（提交检查清单）

- [ ] I reviewed the diff and confirmed that every changed file serves the stated purpose.（已自查差异，确认所有变更文件均与本 PR 的目标相关。）
- [ ] I updated the applicable tests and documentation.（已按需更新相关测试与文档。）
- [ ] I confirm that this PR contains no implementation copied from GPL-licensed projects or projects without a license.（确认本 PR 未复制任何采用 GPL 许可证或未声明许可证的项目的实现。）
- [ ] I confirmed license compatibility and preserved the required notices for any incorporated third-party material.（已确认引入的第三方材料与项目许可证兼容，并保留必要的声明。）
- [ ] I removed sensitive information from the attached evidence.（已对所附验证材料中的敏感信息脱敏。）
