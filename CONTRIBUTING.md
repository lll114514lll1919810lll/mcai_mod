# 贡献指南

感谢你参与 MCAI！当前 `mc-26.2` 分支维护 Minecraft 26.1.2；新功能请基于 `main`，关键修复可按需移植到维护分支。

## 开发与验证

安装 Git 和 JDK 25，在目标分支的工作区运行 `.\gradlew.bat build assembleDist`（Windows），或 `./gradlew build assembleDist`（Linux/macOS）。`build/libs/` 保存构建产物，`build/dist/` 保存分发文件及 `SHA256SUMS.txt`。需要本地归档时运行 Gradle 的 `archiveNightly` 任务。Git 忽略 `build/`、`nightly-builds/` 和旧的 `releases/`；公开版本由 [GitHub Releases](https://github.com/lll114514lll1919810lll/mcai_mod/releases) 分发。

## 提交更改

1. Fork 仓库，从目标分支创建工作分支。
2. 修改代码并执行适用的测试；涉及行为、配置或接口时同步更新 [CODE_WIKI.md](CODE_WIKI.md)。
3. 用户可见文本使用翻译键，并同步更新中英文语言文件；用户文档分别维护中英文版本。
4. 使用 `feat:`、`fix:`、`refactor:`、`docs:` 或 `chore:` 等前缀提交，推送分支并创建 Pull Request，说明变更和验证结果。

## 提交规范

- 采用 `<type>(<optional-scope>): <description>` 格式（Conventional Commits），允许的 `type`：`feat`、`fix`、`refactor`、`perf`、`test`、`docs`、`build`、`ci`、`chore`、`release`
- 推荐启用仓库内置的提交校验钩子：`git config core.hooksPath .githooks`
- 每个提交聚焦单一主题，提交前确保 `.\gradlew.bat test` 通过
- 若修改涉及用户可见文本，需同步更新 `zh_cn.json` 与 `en_us.json`；若涉及架构/命令/配置，需同步更新 [CODE_WIKI.md](CODE_WIKI.md)
- 跨分支同步仅使用 `git cherry-pick -x <sha>` 同步通用代码，勿带入 `gradle.properties` 等 branch-local 文件

项目架构、版本及安全约束见 [AGENTS.md](AGENTS.md) 和 [CODE_WIKI.md](CODE_WIKI.md)。问题反馈请在 GitHub Issues 中提供复现步骤及相关日志。贡献即表示同意按 [MIT License](LICENSE) 发布。
