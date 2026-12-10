## 变更摘要
<!-- 简述本次修改的目的与关键实现 -->

## 目标分支
- [ ] `main`（新功能 / 通用修复优先合入此分支）
- [ ] `mc-26.2`（稳定线关键修复 cherry-pick）
- [ ] `codex/mc-26.4`（26.4 兼容与通用修复 cherry-pick）

## 检查清单
- [ ] 已运行 `.\gradlew.bat test` / `./gradlew check assembleDist` 并通过
- [ ] 已同步更新 `en_us.json` 与 `zh_cn.json`（如涉及用户可见文本）
- [ ] 已同步更新 `CODE_WIKI.md`（如涉及架构、配置或命令变更）
- [ ] 如新增命令，已同步加入 `CommandSafetyChecker.FORBIDDEN_ROOTS`
- [ ] 跨分支同步未带入 branch-local 文件（`gradle.properties`、`build.gradle` 依赖版本、`fabric.mod.json` 兼容范围等）
