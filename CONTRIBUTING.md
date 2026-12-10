# 贡献指南

感谢你参与 MCAI！当前 `mc-26.2` 分支维护 Minecraft 26.1.2；新功能请基于 `main`，关键修复可按需移植到维护分支。

## 开发与验证

需要 Git 和 JDK 25。克隆仓库并切换到目标分支：

```powershell
git clone https://github.com/lll114514lll1919810lll/mcai_mod.git
cd mcai_mod
git checkout mc-26.2  # 新功能改用 main
.\gradlew.bat test
.\gradlew.bat build

# 打包发布产物与 SHA256SUMS.txt（输出到 build/dist/）
.\gradlew.bat assembleDist
```

Linux/macOS 使用 `./gradlew test` 和 `./gradlew build`。构建文件输出到 `build/libs/`；`nightly-builds/` 和 `releases/` 是可选的本地归档目录，均不纳入 Git。正式包通过 GitHub Releases 分发，运行时配置 `config/mcai/` 也不应提交。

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
