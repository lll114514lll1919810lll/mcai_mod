# AGENTS.md

Operating rules for coding agents in this repository. Deep reference: [CODE_WIKI.md](CODE_WIKI.md).

## Project

MCAI is a Minecraft Fabric mod (Java 25, Mojang mappings) that plugs DeepSeek or any OpenAI-compatible API into the game: player chat, approval-gated command execution, automatic chat-log behavior review, and knowledge base search.

- `gradle.properties` is the single source of truth for the Minecraft target and the mod version (`minecraft_version`, `mod_version`). Never hardcode either in code, JAR names, or docs.
- `CODE_WIKI.md` documents architecture, module responsibilities, config fields, and the command matrix. Update it in the same change as any code change.

## Branches

| Branch | Minecraft | Role |
|---|---|---|
| `main` | See `minecraft_version` | Active development |
| `mc-26.2` | See `minecraft_version` | Maintenance line for critical fixes |
| `codex/mc-26.4` | See `minecraft_version` | Compatibility work for the 26.4 line |

- Features go to `main` and are ported forward. Critical bugfixes are cherry-picked to `mc-26.2` and `codex/mc-26.4`.
- Branch-local, never copy between branches: `gradle.properties`, dependency pins in `build.gradle` (`loom`, `fabric`, `modmenu`), the `minecraft` range in `fabric.mod.json`, and the API-dependent command-registration code (see [Version-specific APIs](#version-specific-apis)).
- Everything else — `src/main/java` logic, `src/test`, lang files, docs — stays identical across branches.

## Build & test

```bash
.\gradlew.bat build              # -> build/libs/mcai-<mc>-<ver>.jar, -sources.jar, mcai-lang-pack-<mc>-<ver>.zip
.\gradlew.bat assembleDist       # -> build/dist/ (JAR + sources + lang-pack + SHA256SUMS.txt)
.\gradlew.bat archiveNightly     # -> nightly-builds/<mc>/<ver>/
.\gradlew.bat test               # unit tests (JUnit 5 + Mockito)
.\gradlew.bat runClient          # dev client
```

- JDK 25 is mandatory (`java.toolchain.languageVersion = 25`); `JavaCompile` enforces UTF-8 and `-Xlint:deprecation,unchecked,fallthrough`. Use the committed Gradle wrapper for the current branch.
- CI runs `./gradlew build assembleDist` on `main`, `mc-26.2`, and `codex/mc-26.4`; make sure `.github/workflows/ci.yml` `branches:` lists any new branch you push to.
- The remaining test gap is integration coverage for `ChatHandler` (message flow, concurrency cap, history truncation).

## Architecture

```
src/main/java/com/example/mcai/
  MCAIMod.java   entry point: lifecycle events, config watcher, per-world re-init
  api/           ApiClient (HTTP/SSE transport) · OpenAIClient (facade, tool loop) · ToolDefinitions · ApiResult
  handler/       ChatHandler (orchestrator) · ToolDispatcher · ChatLog · PlayerContextBuilder
                 CommandExecutionService (facade) · CommandSafetyChecker · CommandApprovalManager
                 CommandChainExecutor · ApprovalNotifier · AdminCommandAccess · CommandRegistry
                 AiLifecycleGate · PersonaManager · AIDebugLogger · ThinkingAnimation
  behavior/      ChatReviewSystem · ReviewEngine · ReviewCommandRegistry · PlayerBehaviorTracker
                 PenaltyEvent · PenaltyHistory · PlayerViolation · AdminApprovalQueue
  config/        ModConfig (config/mcai/config.json) · PromptLoader
  kb/            SearchProvider · SearchResult · SearchRouter · WikiSearchProvider
  client/        ModMenuIntegration · config/MCAIConfigScreen
```

Request flow: `!ai`/`/ai` → `ChatHandler` on a worker thread → context + history → `OpenAIClient` tool loop → `ToolDispatcher` → (commands) `CommandExecutionService` → approval future → reply validated by `AiLifecycleGate` → applied on the server thread.

### Runtime files (never commit)

`config/mcai/` holds `config.json`, `system_prompt.txt`, `review_prompt.txt`, `personas/`; `logs/` and `run/` are local. Run `archiveNightly` to copy the distribution to `nightly-builds/<MC_VERSION>/<MOD_VERSION>/` locally. Git ignores `build/`, `nightly-builds/`, and the legacy `releases/` directory. GitHub Releases distributes published builds. Keep the Gradle Wrapper JAR in Git.

## Conventions

- **Mojang mappings only.** Never mix in Yarn names; multi-version support was dropped because it compiled and then crashed with `NoClassDefFoundError`.
- **i18n mandatory.** All user-facing text is `Component.translatable("mcai.xxx")`; files are `src/main/resources/assets/mcai/lang/{en_us,zh_cn}.json`. Approval IDs use `%s`, not `%d`; re-apply color codes after every placeholder.
- **Docs are bilingual, not mixed.** `README.md` (zh) + `README_EN.md` (en); same for `USER_GUIDE*`.
- **Commit messages** follow `<type>(<optional-scope>): <description>` with `feat`, `fix`, `refactor`, `perf`, `test`, `docs`, `build`, `ci`, `chore`, `release` (e.g. `release: v1.7.2-beta.1-mc26.4`). Enable the repo hook via `git config core.hooksPath .githooks`.

## Versioning

`mod_version` is the mod's SemVer 2.0.0 version; `minecraft_version` is the compatibility target. Pick the next version from the last stable release of that branch: MAJOR for breaking changes, MINOR for features, PATCH for fixes; reset lower components.

| Version | When | Distribution |
|---|---|---|
| `X.Y.Z-alpha.N` | Internal milestone (start at `alpha.1`) | Local only |
| `X.Y.Z-beta.N` | Approved public beta (start at `beta.1`, bump N per beta) | GitHub pre-release |
| `X.Y.Z-rc.N` | Release candidate ready for final verification | GitHub pre-release |
| `X.Y.Z` | Target approved for stable | GitHub Release, marked Latest |

Ordinary commits, reviews, merges, and rebuilds keep the current `mod_version` — `build.gradle` embeds `Git-Commit`, `Git-Branch`, and `Git-Dirty` in the JAR `META-INF/MANIFEST.MF`, and expands `fabric.mod.json`'s `version` to `${mod_version}+mc${minecraft_version}`. Any revised *published* build needs a new version. Keep alpha tags local. The release workflow runs for matching pushed tags, including alpha tags. For a public release, push a `v<MOD_VERSION>-mc<MC_VERSION>` tag. The [release workflow](.github/workflows/release.yml) validates it against `gradle.properties` and publishes the files in `build/dist/`.

## Version-specific APIs

| Concern | `main` / `mc-26.2` | `codex/mc-26.4` |
|---|---|---|
| Command arguments | Brigadier `StringArgumentType` / `LongArgumentType` | Mojang serializable `StringArgument` / `LongArgument` / `IntegerArgument` |
| Admin gate | `.requires(CommandExecutionService::isAdminOrConsole)` | `AdminCommandAccess` (serializable requirement + `adminOnly()` wrapper) |
| Dynamic suggestions | raw `SuggestionProvider` | `SuggestionProviders.serverOnly(...)` |
| Running a parsed command | `getCommands().getDispatcher().execute(cmd, src)` | `parseBox().parse(...)` + `Commands.performCommand(src, parsed, cmd)`; `getDispatcher()` is unavailable |
| `/aireview` registration | after `SERVER_STARTED`, through the stored dispatcher | inside `CommandRegistrationCallback` when `selection == DEDICATED` |
| Command source | `createCommandSourceStack().with*()` on `main`. Explicit `CommandSourceStack` constructor on `mc-26.2` | `server.createCommandSourceStack().with*()` |
| Mod Menu pin | `build.gradle` | `modmenu_version` in `gradle.properties` |

## API gotchas

- `ResourceLocation` / `Identifier` moved — not at `net.minecraft.util` or `net.minecraft.resources`.
- `CustomPacketPayload.type()`, not `writeId()`; `Screenshot.captureScreenshot` takes a `File`.
- API JSON can return `JsonNull` — guard with `isJsonNull()` before casting `content` / `tool_calls`.
- `Minecraft.setScreen()` is gone: use `setScreenAndShow()`, and the config screen must return `true` from `canInterruptWithAnotherScreen()`.
- 26.3+ uses SDL3 input: `Screen.keyPressed(KeyEvent)` works, but key codes differ from GLFW scancodes.

### Mojang ↔ Yarn (porting reference)

| Mojang | Yarn (1.21.x) |
|---|---|
| `CommandSourceStack` / `Commands.literal()` | `ServerCommandSource` / `CommandManager.literal()` |
| `Component.literal()` | `Text.literal()` |
| `ServerPlayer` / `ServerLevel` | `ServerPlayerEntity` / `ServerWorld` |
| `player.level()` / `player.blockPosition()` | `player.getEntityWorld()` / `player.getBlockPos()` |
| `server.getPlayerList()` | `server.getPlayerManager()` |
| `sendSystemMessage` / `sendSuccess` / `sendFailure` | `sendMessage` / `sendFeedback` / `sendError` |
| `player.isRemoved()` | `player.isDisconnected()` |
| `LevelBasedPermissionSet.OWNER` | `LeveledPermissionPredicate.OWNERS` |

## Threading

- AI work runs on `MCAI-Worker` daemon threads; review cycles on `MCAI-Review`; config watching on `MCAI-ConfigWatcher`; each command chain on `MCAI-Chain-<id>`.
- All Minecraft API calls (messages, commands) happen on the server thread via `server.execute(...)`.
- Never call `animation.shutdown()` — daemon schedulers self-clean, and killing them crashes permanently on world switch.
- Config watcher: shut the scheduler down *before* closing the `WatchService`, or `ClosedWatchServiceException` repeats on stop.
- Once-only init: `onInitialize()` runs a single time, so `SearchRouter`, `ToolDispatcher`, and `ChatReviewSystem` must be rebuilt in `SERVER_STARTED`; `ChatHandler.toolDispatcher` is `volatile` with a setter for that reason.

## Hard constraints

- The AI never emits raw commands. Every command goes through the `execute_minecraft_command` tool; `handleResponse()` blocks replies that start with `/`.
- Approval IDs are globally unique and incrementing — never list indices. Cancel is owner-only (`/aicancel`).
- Strict whitelist: exact token match on root or root + one sub-command, rules restricted to 1–2 tokens of `[a-z0-9_-]`, invalid rules dropped with a warning. Prefix matching is forbidden (`data get` must not whitelist `data getevil`). `say`, `title`, `tell`, `msg`, `w`, `scoreboard`, `fetchprofile` are deliberately not whitelisted.
- `CommandSafetyChecker.FORBIDDEN_ROOTS` must cover every command root registered by `CommandRegistry` / `ReviewCommandRegistry`; a missing entry would let the AI drive `/aikill` and friends.
- Single commands and chains both read `approvalTimeoutMinutes` (no hardcoded timeout) and both clean up through `CommandApprovalManager.resolve(id, result)`, which drops the ID, the player index, and completes the future.
- Command chains are capped by `maxChainCommands` (default 10) with 0–10 s intervals (`MAX_CHAIN_INTERVAL`).
- Every AI reply passes `AiLifecycleGate` before it reaches history, the chat log, or a player, so a world switch or restart cannot leak an old reply. Chat logs are cleared on world entry.
- Cooldown and concurrency rejections are private — the error goes to the requester only, and the check runs *before* any chat broadcast. `aiMaxConcurrent = 0` means unlimited and must survive validation.
- Behavior review is a three-tier ladder — score → yellow card → red card — driven by `reviewIntervalMinutes` (30), `yellowCardThreshold` (−30), `redCardThreshold` (−60) and `scoreRecoveryPerInterval` (5), recovering toward 0 and never above. Admin players are labelled `(管理员)` in the roster sent to the AI and skipped by `ReviewEngine` before any penalty is applied.
- Review can use its own endpoint/key/model; empty fields fall back to the chat config. `/airesetprompts` is admin/console only; `/aireload` rescans `config/mcai/personas/` and falls back to `default` (persisted) when the active persona is missing or invalid.
- `AIDebugLogger` is stopped on `SERVER_STOPPING` to reset its flag and close file handles.
- Ship the auto-built forced resource pack (`mcai-lang-pack-<MC_VERSION>-<MOD_VERSION>.zip`, built from `mcai-lang-pack/pack.mcmeta` + `src/main/resources/assets/mcai/lang/`) for translation when the client mod is absent; installing MCAI on both sides is the recommended setup.

## Regression traps

- Approval methods (`approve*` / `reject*`) must not send error messages — `CommandRegistry` centralizes error handling, otherwise a successful chain reports "invalid ID".
- Never cache `SearchRouter` or `ToolDispatcher` across `/aireload` or world restarts; fetch the current instance from `MCAIMod`.
- Timed-out searches need `future.cancel(true)` plus a bounded pool, or stuck tasks starve the pool.
- The approval timeout exists in config — a hardcoded 3 minutes desynchronized the UI hint from the real wait.
- Mocking Minecraft classes is impractical; extract pure logic (`CommandSafetyChecker`, `CommandApprovalManager`, `AiLifecycleGate`, `ModConfig.load(Path)`) to keep security paths unit-testable.

## Open work

- Integration test for `ChatHandler` (flow, concurrency cap, history truncation).
- Queue instead of reject when the concurrency cap is hit; API retry with backoff; circuit breaker; load test.
- `ModConfig` is oversized, history is memory-only, and there is no audit log.
- `tools/wiki_to_kb.py` needs `requests` and `beautifulsoup4`.
