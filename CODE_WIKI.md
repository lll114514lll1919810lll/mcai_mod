# MCAI Code Wiki

> Minecraft Fabric Mod —— 将 AI 助手深度集成到 Minecraft 服务器中，实现智能对话、命令执行、知识库搜索与自动行为审查。

---

## 目录

1. [项目总览](#1-项目总览)
2. [架构设计](#2-架构设计)
3. [模块详解](#3-模块详解)
4. [核心类与函数说明](#4-核心类与函数说明)
5. [依赖关系图](#5-依赖关系图)
6. [事件生命周期](#6-事件生命周期)
7. [运行与构建](#7-运行与构建)
8. [配置与资源](#8-配置与资源)
9. [v1.7.2-alpha.1 安全与可靠性加固](#9-v172-alpha1-安全与可靠性加固)

---

## 1. 项目总览

### 1.1 基本信息

| 属性 | 值 |
|---|---|
| 项目名称 | MCAI（AI Assistant for Minecraft） |
| Mod ID | `mcai` |
| Minecraft 目标版本 | `gradle.properties` 中的 `minecraft_version` |
| Java 版本 | 25 |
| 构建系统 | Gradle Wrapper + Fabric Loom（见 `loom_version`） |
| Fabric Loader | 见 `loader_version` |
| Fabric API | 见 `fabric_version` |
| 映射 | Mojang Mappings |
| 许可证 | MIT |
| 目标环境 | 专用服务器 + 客户端（`environment: *`） |

**分支说明**：
- `codex/mc-26.4` — 正式版兼容分支
- `main` — 活跃开发分支
- `mc-26.2` — 旧版维护分支
- 新功能统一进 `main`，关键修复可移植到其余分支；各分支目标以各自的 `gradle.properties` 为准

### 1.2 核心功能

| 功能 | 说明 | 触发方式 |
|---|---|---|
| AI 对话 | 玩家通过前缀（默认 `!ai`）与 AI 助手对话 | `!ai <消息>` 或 `/ai <消息>` |
| 命令执行 | AI 通过工具调用执行 Minecraft 命令（危险命令走审批） | AI 自动触发 `execute_minecraft_command` |
| 命令链 | 多条命令打包为一个审批单元，支持执行间隔 | AI 自动触发 `execute_command_chain` |
| 知识库搜索 | 搜索 Minecraft Wiki（zh_cn / en_us）获取游戏知识 | AI 自动触发 `search_knowledge_base` 或 `/aikb` |
| 行为审查 | 定时（默认 30 分钟）AI 自动分析聊天记录并处罚违规玩家 | 自动周期运行 |
| 人格系统 | 切换 AI 人格（傲娇、海盗、中二病、村民、猪灵等） | `/aipersona set <index>` |
| Mod Menu 集成 | 客户端 GUI 配置界面 | Mod Menu → MCAI → Config |
| 调试日志 | 记录 AI 交互全流程（思考、工具调用、回复） | `/aidebug start` |

### 1.3 目录结构

```
mc/
├── src/main/java/com/example/mcai/
│   ├── MCAIMod.java                  # Mod 主入口
│   ├── api/                          # AI API 客户端层
│   │   ├── ApiClient.java            # HTTP 传输层
│   │   ├── ToolDefinitions.java      # 工具定义构建
│   │   ├── OpenAIClient.java         # 门面类（业务逻辑）
│   │   └── ApiResult.java            # 结果封装 record
│   ├── handler/                      # 核心处理层（Orchestrator）
│   │   ├── ChatHandler.java
│   │   ├── AiLifecycleGate.java      # AI 请求生命周期闸门（跨世界回调隔离）
│   │   ├── ChatLog.java
│   │   ├── CommandExecutionService.java  # 命令执行门面（对外 API 不变）
│   │   ├── AdminCommandAccess.java      # 可序列化的管理员命令入口与服务端校验
│   │   ├── CommandSafetyChecker.java     # 归一化 / 禁用列表 / 严格模式白名单（纯逻辑）
│   │   ├── CommandApprovalManager.java   # 全局 ID / pending 映射 / 统一清理入口
│   │   ├── CommandChainExecutor.java     # 单命令与命令链调度、结果汇总
│   │   ├── ApprovalNotifier.java         # 管理员广播 + 可点击审批组件
│   │   ├── CommandRegistry.java
│   │   ├── ToolDispatcher.java
│   │   ├── PlayerContextBuilder.java
│   │   ├── ThinkingAnimation.java
│   │   ├── PersonaManager.java
│   │   └── AIDebugLogger.java
│   ├── behavior/                     # 行为审查子系统
│   │   ├── ChatReviewSystem.java
│   │   ├── ReviewEngine.java
│   │   ├── ReviewCommandRegistry.java
│   │   ├── AdminApprovalQueue.java
│   │   ├── PlayerBehaviorTracker.java
│   │   ├── PenaltyHistory.java
│   │   ├── PenaltyEvent.java
│   │   └── PlayerViolation.java
│   ├── config/                       # 配置管理
│   │   ├── ModConfig.java
│   │   └── PromptLoader.java
│   ├── kb/                           # 知识库搜索子系统
│   │   ├── SearchProvider.java       # 抽象接口
│   │   ├── SearchResult.java
│   │   ├── SearchRouter.java
│   │   └── WikiSearchProvider.java
│   └── client/                       # 客户端专用
│       ├── ModMenuIntegration.java
│       └── config/
│           └── MCAIConfigScreen.java
├── src/main/resources/
│   ├── assets/mcai/lang/             # i18n 语言文件
│   │   ├── en_us.json
│   │   └── zh_cn.json
│   ├── mcai/                         # 内置人设文件（JSON）
│   │   ├── personas/                 # 通用人格（tsundere, pirate, chuuni, gentle）
│   │   └── mc_personas/              # 游戏角色人格（villager, piglin, ender_dragon, creeper）
│   └── fabric.mod.json
│   ├── create_mod.json
│   └── LICENSE*.txt
├── src/test/java/com/example/mcai/   # JUnit 5 单元测试（16 个测试类 / 208 个 @Test）
│   ├── api/  behavior/  config/  handler/  kb/
│   └── handler/CommandSafetyCheckerTest.java 等 5 个 1.7.2 新增测试类
├── tools/
│   └── wiki_to_kb.py                 # Wiki 抓取脚本
├── gradle.properties                 # 版本号、依赖版本
├── build.gradle                      # Gradle 构建脚本
└── settings.gradle
```

---

## 2. 架构设计

### 2.1 分层架构图

```
┌─────────────────────────────────────────────────────────────┐
│                      Minecraft Server                        │
│  ┌─────────────────────────────────────────────────────────┐ │
│  │                  CommandRegistry                       │ │
│  │   /ai  /aikb  /aiaccept  /aireject  /aicancel  ...    │ │
│  └────────────┬────────────────────────┬──────────────────┘ │
│               │                        │                    │
│  ┌────────────▼─────────┐   ┌─────────▼───────────────────┐ │
│  │     ChatHandler       │   │  ReviewCommandRegistry      │ │
│  │  (AI 对话编排)        │   │  (审查系统命令)              │ │
│  │  + AiLifecycleGate    │   │                             │ │
│  └────┬──────────┬──────┘   └─────────┬───────────────────┘ │
│       │          │                     │                     │
│  ┌────▼──┐ ┌─────▼──────────────┐  ┌───▼───────────────────┐ │
│  │  ToolDispatcher     │  ChatReviewSystem                 │ │
│  │  (工具调用路由)      │  (审查编排)                       │ │
│  └──┬───┘ └────────┬────────────┘  └───┬───────────────────┘ │
│     │               │                   │                    │
│  ┌──▼──┐  ┌────────▼─────────┐   ┌──────▼───────┐            │
│  │OpenAIClient│ │CommandExecutionService│ │ ReviewEngine │    │
│  │(AI API 调用)│ │(门面：审批 + 命令执行) │ │(AI 审查调用) │    │
│  └──┬──┘  └────────┬─────────┘   └──────┬───────┘            │
│                    │                                          │
│      ┌─────────────┴──────────────┬───────────────┐           │
│      ▼              ▼             ▼               ▼           │
│  CommandSafety  CommandApproval CommandChain  Approval        │
│  Checker        Manager         Executor      Notifier        │
│                                                                │
│  ┌─────────────────────────────────────────────┐              │
│  │   SearchRouter (Wiki)  ← ToolDispatcher       │              │
│  └─────────────────────────────────────────────┘              │
│                                                                │
│  ┌─────────────────────────────────────────────┐              │
│  │          PlayerBehaviorTracker +             │              │
│  │          PenaltyHistory (持久化)              │              │
│  └─────────────────────────────────────────────┘              │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
                   ┌─────────────────────┐
                   │   ModConfig (config  │
                   │   .json 热重载)      │
                   └─────────────────────┘
```

### 2.2 核心设计理念

#### 服务定位器模式
MCAIMod 单例持有所有子系统实例，通过 `MCAIMod.getInstance()` + getter 方法实现服务定位。各子模块通过构造函数或 setter 注入依赖。

#### 事件驱动 + 生命周期钩子
- `ModInitializer.onInitialize()` — Mod 加载时初始化
- `ServerLifecycleEvents.SERVER_STARTED` — 进入世界时推进 `AiLifecycleGate` 代号、取消在途 AI 请求、重建线程池（退出世界时线程池已关闭）
- `ServerLifecycleEvents.SERVER_STOPPING` — 退出世界时推进生命周期代号、取消在途 AI 请求并清理资源
- `ServerPlayConnectionEvents.DISCONNECT` — 玩家断开时清理上下文
- `ServerMessageEvents.CHAT_MESSAGE` / `ALLOW_CHAT_MESSAGE` / `GAME_MESSAGE` — 聊天拦截

#### 异步线程池策略

| 线程池 | 创建位置 | 用途 | 关闭时机 |
|---|---|---|---|
| `MCAI-Worker` (4~8 线程, queue 32) | ChatHandler | AI 对话请求处理（登记在 `inFlightRequests`） | 不关闭（daemon），`killAIThreads()` 重建 |
| `MCAI-SearchRouter` (`ThreadPoolExecutor(0-16, SynchronousQueue)` + `Semaphore(4)`) | SearchRouter | Wiki 在线搜索，超时即 `cancel(true)` | `SERVER_STOPPING` |
| `MCAI-UI` (单线程 Scheduler) | ThinkingAnimation | "思考中" 动画 | 不关闭（daemon） |
| `MCAI-Review` (单线程 Scheduler) | ChatReviewSystem | 定时审查任务 | `SERVER_STOPPING` |
| `MCAI-ConfigWatcher` (单线程 Scheduler) | MCAIMod | 配置文件热重载 | `SERVER_STOPPING` |
| `MCAI-Chain-{id}` (临时线程, daemon) | CommandChainExecutor | 命令链执行，可被 interrupt 取消 | 执行完毕自动结束 |

#### 审批机制

命令执行的核心安全机制：

```
AI 调用 execute_minecraft_command
        │
        ▼
CommandSafetyChecker.needsApproval(command)   ← 分词后精确匹配，非前缀匹配
        │
   ┌────┴────┐
   │Yes      │No
   ▼         ▼
CommandApprovalManager.registerCommand   CommandChainExecutor.runOnServerThread
 → ApprovalNotifier 广播审批组件          server.execute() 直接执行 + 广播
 → future.get(approvalTimeoutMinutes)     等待 commandExecTimeoutSeconds
        │
   ┌─/aiaccept <id>── /aireject <id>── /aicancel <id>── 玩家断线 ─┐
   └──────────────────────────────────────────────────────────────┘
   全部经 CommandApprovalManager.resolve(id, result) 统一清理
   （移除 ID + 玩家索引 + complete future + 必要时中断命令链）
```

---

## 3. 模块详解

### 3.1 入口模块：MCAIMod.java

**文件**: [MCAIMod.java](./src/main/java/com/example/mcai/MCAIMod.java)

职责：Mod 主入口，负责所有子系统的初始化、事件注册与生命周期管理。

#### 3.1.1 初始化流程（`onInitialize()`）

```
1. config = ModConfig.load()
2. 触发 PromptLoader 创建默认 system_prompt.txt / review_prompt.txt
3. searchRouter = new SearchRouter(config, new WikiSearchProvider(...))
4. aiClient = new OpenAIClient(config)
5. reviewClient = new OpenAIClient(config, reviewEndpoint, reviewKey, reviewModel)
6. personaManager = new PersonaManager()   // 提取内置人设文件
7. chatLog = new ChatLog()
8. animation = new ThinkingAnimation()
9. contextBuilder = new PlayerContextBuilder()
10. cmdExec = new CommandExecutionService(this)
11. toolDispatcher = new ToolDispatcher(searchRouter, cmdExec, this)
12. chatHandler = new ChatHandler(this, chatLog, animation, contextBuilder, cmdExec, toolDispatcher)
13. cmdReg = new CommandRegistry(chatHandler, cmdExec)
14. behaviorTracker = new PlayerBehaviorTracker(config)
15. 通过 CommandRegistrationCallback 注册 14 个 /ai* 命令；专用服务器额外注册 /aireview
16. 注册 ServerPlayConnectionEvents.DISCONNECT
17. 注册 ServerLifecycleEvents.SERVER_STARTED / SERVER_STOPPING
    （两者都会 advance() lifecycleGate 并 cancelInFlightRequests()）
18. chatHandler.registerChatInterceptor()
19. startConfigWatcher()
```

#### 3.1.2 SERVER_STARTED 事件处理

关键逻辑：
- `lifecycleGate.advance()` —— 推进生命周期代号，使上一世界的所有在途 AI 请求失效
- `chatHandler.cancelInFlightRequests()` —— 取消仍挂在线程池里的旧请求
- 清空聊天记录（防止跨世界数据泄漏）
- **重新初始化 SearchRouter** —— 进入新世界时旧线程池已在退出时关闭
- **重新初始化 ToolDispatcher** 并同步 ChatHandler 中的引用
- 仅专用服务器启用 ChatReviewSystem（单人世界环境跳过）

#### 3.1.3 SERVER_STOPPING 事件处理

清理顺序（**严格有序**）：
1. `lifecycleGate.advance()` — 推进生命周期代号，旧世界的 AI 回复立即失效
2. `chatHandler.cancelInFlightRequests()` — 取消全部在途 AI 请求
3. `chatReviewSystem.stop()` — 先停止审查调度
4. `behaviorTracker.saveImmediate()` — 持久化玩家分数
5. `debugLogger.stop()` — 关闭调试文件（重置 enabled 标志）
6. `watcherScheduler.shutdownNow()` — 先关闭调度器
7. `configWatcher.close()` — 再关闭 WatchService（顺序不能反）
8. `searchRouter.shutdown()` — 关闭搜索线程池

#### 3.1.4 配置热重载

实现双重保障机制：

| 机制 | 说明 |
|---|---|
| WatchService + 2 秒防抖 | 文件变更时触发 `reloadConfig()` |
| 兜底轮询（5 秒） | 检查文件修改时间戳变化 |
| 服务器线程执行 | 通过 `server.execute()` 在主线程安全执行重载 |

`reloadConfig()` 完整刷新链：
- 重新加载 ModConfig
- 清除并重新加载 system/review prompt
- 重建 aiClient 和 reviewClient
- 关闭旧 SearchRouter 并重建
- 重建 ToolDispatcher，更新 ChatHandler 引用
- 刷新 persona 列表
- 校验激活的 persona 是否仍有效，无效则自动回退 `default`

#### 3.1.5 生命周期闸门：AiLifecycleGate.java

**文件**: [AiLifecycleGate.java](./src/main/java/com/example/mcai/handler/AiLifecycleGate.java)

**职责**：隔离旧世界的 AI 回调，防止跨世界数据污染。约 53 行，仅依赖 `AtomicLong`，可独立单元测试。

**问题背景**：AI 请求在 worker 线程上可能耗时数十秒，期间玩家可能退出单人世界、切换世界或重启服务器。若不校验，旧请求返回时会把回复广播到**新世界**，并写入新世界的聊天日志与对话历史。

| 方法 | 说明 |
|---|---|
| `current()` | 返回当前生命周期代号（初始 1） |
| `capture()` | 请求提交时捕获当前代号 |
| `advance()` | 推进到新代号，使所有在途请求失效；`SERVER_STARTED` 与 `SERVER_STOPPING` 都会调用 |
| `isCurrent(captured)` | 判断某个请求是否仍属于当前生命周期 |
| `runIfCurrent(captured, action)` | 仅当代号匹配时才执行动作，返回是否执行 |

`MCAIMod` 持有 `private final AiLifecycleGate lifecycleGate`，通过 `getLifecycleGate()` 暴露。

---

### 3.2 API 模块：api/

#### 3.2.1 ApiClient.java（HTTP 传输层）

**文件**: [ApiClient.java](./src/main/java/com/example/mcai/api/ApiClient.java)

HTTP 传输层，负责发送 API 请求和解析响应。约 95 行。

| 方法 | 用途 |
|---|---|
| `sendAndParseMessage(bodyJson)` | 发送 POST 请求，根据配置选择流式/非流式模式 |
| `sendAndParseMessageSync(bodyJson)` | 非流式请求，等待完整响应 |
| `sendAndParseMessageStream(bodyJson)` | 流式请求（SSE），逐行解析 delta |

#### 3.2.2 ToolDefinitions.java（工具定义构建）

**文件**: [ToolDefinitions.java](./src/main/java/com/example/mcai/api/ToolDefinitions.java)

AI 工具定义构建器，负责构建 OpenAI 兼容的 tools JSON 数组。约 165 行。

| 方法 | 用途 |
|---|---|
| `buildAll()` | 构建所有 10 个工具定义 |

#### 3.2.3 OpenAIClient.java（门面类）

**文件**: [OpenAIClient.java](./src/main/java/com/example/mcai/api/OpenAIClient.java)

AI API 客户端门面类，组合 ApiClient 和 ToolDefinitions，提供 chat/chatSimpleFull 方法。约 210 行。

**两种构造方式**：
- `OpenAIClient(ModConfig config)` — 使用主聊天系统配置
- `OpenAIClient(ModConfig config, endpoint, apiKey, model)` — 用于审查系统独立模型

**核心数据类**：

| 类 | 说明 |
|---|---|
| `ToolCall` | AI 返回的工具调用请求（id, name, arguments） |
| `ChatMessage` | 聊天消息（role, content, toolCalls, toolCallId, reasoningContent） |
| `ChatSimpleResult` | 简单响应结果（content, reasoningContent） |

**方法**：

| 方法 | 用途 |
|---|---|
| `chat(messages, toolExecutor)` | 完整的多轮工具调用循环，最多 `maxToolCalls` 轮，总超时 `apiLoopTimeoutSeconds`（默认 300 秒） |
| `chatSimpleFull(messages)` | 无工具的单轮调用，用于行为审查 |

**工具定义清单**（AI 可调用的 10 个工具）：

| 工具名 | 参数 | 说明 |
|---|---|---|
| `search_knowledge_base` | query (string) | 搜索 Minecraft Wiki（最多 10 条） |
| `execute_minecraft_command` | command (string) | 执行单条 Minecraft 命令 |
| `execute_command_chain` | commands (string[]), interval (int, 0-10) | 命令链，最多 10 条 |
| `get_server_status` | 无 | 服务器状态（时间/天气/生物群系/TPS） |
| `get_game_rules` | 无 | 游戏规则状态 |
| `get_debug_info` | 无 | F3 调试信息 |
| `get_installed_mods` | 无 | 已安装 Mod 列表 |
| `get_player_effects` | 无 | 玩家药水效果 |
| `get_player_advancements` | 无 | 玩家进度 |
| `get_player_inventory` | 无 | 玩家物品栏 |

**`chat()` 方法超时保护**：
- 总时长 `apiLoopTimeoutSeconds`（默认 300 秒）超时后，强制追加一条 user 消息让 AI 收敛："本轮工具调用次数已用完。请基于已有信息给出最终回答"
- 最终调用不带 tools 定义
- `reasoning_content` 在每轮循环中自动捕获并传递

**sendAndParseMessage() 内部方法**：
- HTTP 连接超时 `apiConnectTimeoutSeconds`（默认 10 秒）
- 单次请求超时 `apiRequestTimeoutSeconds`（默认 60 秒）
- 支持 DeepSeek 兼容模式（Bearer token 认证）
- 错误处理：JSON error message 优先返回，否则返回 HTTP 状态码

#### 3.2.2 ApiResult.java

**文件**: [ApiResult.java](./src/main/java/com/example/mcai/api/ApiResult.java)

轻量级结果封装 record：`ApiResult<T>(value, error, success)`。

```java
ApiResult.ok(value)    // 成功
ApiResult.err(message) // 失败
```

---

### 3.3 核心处理层：handler/

#### 3.3.1 ChatHandler.java

**文件**: [ChatHandler.java](./src/main/java/com/example/mcai/handler/ChatHandler.java)

**职责**：AI 对话编排中心，负责聊天拦截、上下文构建、API 调用调度、历史管理、安全防护。

**关键字段**：

| 字段 | 类型 | 说明 |
|---|---|---|
| `toolDispatcher` | `volatile ToolDispatcher` | **volatile** —— 退出再进世界后引用需要更新 |
| `aiExecutor` | `ThreadPoolExecutor` | 4~8 线程的线程池，队列容量 32 |
| `history` | `ConcurrentHashMap<UUID, LinkedList<ChatMessage>>` | 每玩家的对话历史 |
| `lastAICallTime` | `ConcurrentMap<UUID, Long>` | 冷却时间戳 |
| `concurrentNonAdminCalls` | `AtomicInteger` | 非管理员并发计数器 |
| `chatEnabled` | `volatile boolean` | 全局对话开关 |
| `inFlightRequests` | `ConcurrentMap<Long, Future<?>>` | 在途 AI 请求登记表（key = 自增请求序号），停服/切世界时取消 |
| `requestSeq` | `AtomicLong` | 请求序号发生器，作为 `inFlightRequests` 的 key |

**线程池配置**：
```java
new ThreadPoolExecutor(4, 8, 60L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(32),
    r -> { Thread t = new Thread(r, "MCAI-Worker"); t.setDaemon(true); return t; },
    (r, executor) -> {
        MCAIMod.LOGGER.warn("AI executor queue full, task rejected");
        throw new RejectedExecutionException("AI executor queue full");
    });
```

**队列满处理（拒绝策略）**：双层保护——① `isAiBusy()`（队列剩余容量为 0）在提交任务前预检，队列满时直接回复 `mcai.chat.concurrent_limit` 避免进入 API 调用；② 自定义 `RejectedExecutionHandler` 抛出 `RejectedExecutionException`，作为 TOCTOU 窗口（预检通过后队列被其他任务填满）的安全网，由 `catch (RejectedExecutionException)` 块回滚并发计数器、冷却时间并通知玩家。玩家与控制台入口（handleAIQuery / handleConsoleAIQuery）均已覆盖。

**killAIThreads()**：销毁所有 AI 工作线程并重建线程池，调用 `cancelInFlightRequests()` 取消在途请求，同时重置并发计数器。被 `/aikill` 命令调用。

**cancelInFlightRequests() / getInFlightRequestCount()**：`inFlightRequests` 是「请求序号 → Future」的登记表。`handleAIQuery` 提交任务后把 `Future` 放入表中（并处理「任务在 put 之前已完成」的竞态），在 `finally` 中移除自身。`cancelInFlightRequests()` 对所有未完成 Future 调用 `cancel(true)` 并清空登记表，由 `MCAIMod` 在 `SERVER_STARTED` / `SERVER_STOPPING` 以及 `killAIThreads()` 中调用。

**跨世界生命周期隔离（generation guard）**：每个 AI 请求在提交时用 `mod.getLifecycleGate().capture()` 捕获代号，AI 返回后先在线程池线程上校验 `isCurrent(lifecycle)`，再在 `server.execute(...)` 回调内部**再次**校验。任一校验失败即整段丢弃——不写对话历史、不写 `ChatLog`、不向玩家发送消息；错误分支与异常分支同样受该守卫保护。`handleConsoleAIQuery` 使用同一套守卫。

##### `handleAIQuery(player, query)` — 玩家调用链路

```
1. debugLogger.logQuery() — 记录查询
2. 限频检查（冷却 + 并发数）—— 管理员不受限
3. history.computeIfAbsent() — 获取玩家对话历史
4. animation.start() —— 发送"思考中"动画
5. mod.getLifecycleGate().capture() —— 捕获当前世界生命周期代号
6. 提交到 aiExecutor 线程池，并把返回的 Future 登记进 inFlightRequests
7. 在线程池中：
   a. contextBuilder.build() —— 构建玩家上下文（版本/在线玩家/坐标/时间/HP...）
   b. 组装消息列表（按顺序）：
      [1] system prompt
      [2] persona prompt（非 default 时注入）
      [3] 最近聊天记录（chatLog.peek() + sanitizeChatLogForPrompt）
      [4] 处罚历史摘要（PenaltyHistory.getSummary()）
      [5] 历史对话（按 contextMaxChars 截断）
      [6] user message（玩家上下文 + sanitizeForPrompt）
   c. mod.getAiClient().chat(messages, toolDispatcher::dispatch) —— AI 调用
   d. 返回后校验 isCurrent(lifecycle)，旧世界请求直接丢弃
8. 结果回 server.execute() 主线程处理（回调内**再次**校验生命周期）：
   a. animation.done()
   b. handleResponse() —— 安全检查（不允许 / 开头）
   c. broadcastSystemMessage() —— 广播回复
   d. 更新对话历史（trimHistoryByChars 自动截断）
9. finally：从 inFlightRequests 移除自身；回滚并发计数器
10. RejectedExecutionException 时回滚冷却时间和计数器
```

##### `handleConsoleAIQuery(src, query)` — 控制台调用链路

类似但使用 `toolDispatcher.dispatchConsole()`（统一走 executeCommand/submitChain，player=null 无需审批），玩家上下文替换为服务器概况；同样在提交时 `capture()`、写回前 `isCurrent()` 校验，旧世界回复直接丢弃。

##### `handleResponse(player, response)` — 响应安全处理

**安全策略**：AI 禁止在文本中输出以 `/` 开头的命令。检测到则：
- 广播警告（`mcai.chat.blocked_text_command`）
- 拒绝执行
- 记录 `[blocked]` 到聊天日志

##### `sanitizeForPrompt(playerName, message)` — Prompt Injection 防护

```java
// 1. 去除控制字符（保留 \n \t）
// 2. 截断到 500 字符
// 3. 用 [PLAYER:xxx] 结构化分隔符包裹
return "[PLAYER:" + playerName + "] " + clean;
```

##### `sanitizeChatLogForPrompt(chatLog)` — 聊天记录清洗

逐行过滤，去除所有控制字符（0x00-0x1F, 0x7F），保留可打印内容。

##### `registerChatInterceptor()` — 聊天事件监听

监听 3 个 Fabric 事件：

| 事件 | 作用 |
|---|---|
| `CHAT_MESSAGE` | 记录所有聊天到 ChatLog |
| `ALLOW_CHAT_MESSAGE` | 拦截以 `triggerPrefix` 开头的消息，转发给 AI 处理并阻断广播 |
| `GAME_MESSAGE` | 捕获系统消息（格式 `[来源] 内容`）到 ChatLog |

#### 3.3.2 CommandExecutionService.java

**文件**: [CommandExecutionService.java](./src/main/java/com/example/mcai/handler/CommandExecutionService.java)

**职责**：命令执行与审批子系统的**门面（facade）**。保留原有对外 API 不变，内部委托给 4 个单一职责协作者；1.7.1 时约 840 行，1.7.2 拆分后约 500 行。

##### 五个类的职责划分

| 类 | 行数 | 职责 | 依赖 Minecraft？ |
|---|---|---|---|
| `CommandExecutionService` | ~500 | 门面：保留全部公开 API；持有 `mod` / `approvals` / `chainExecutor` / `notifier`；提供 `executeAsOp` 的真实命令执行与命令源构造 | 是 |
| `CommandSafetyChecker` | ~208 | 纯逻辑安全判定：`normalize()` / `tokens()` / `rootOf()` / `isForbidden()` / `needsApproval()` / `isValidRule()` / `isStrictMode()`；常量 `FORBIDDEN_ROOTS`、`DEFAULT_SAFE_COMMANDS`、`MAX_RULE_DEPTH=2` | **否**（可直接单测） |
| `CommandApprovalManager` | ~211 | 审批状态：`idGenerator`（`AtomicLong`，全局单调、永不复用）、`pendingById` / `pendingChains` / `pendingByPlayer`；唯一清理入口 `resolve(long, String)` | 仅透传上下文引用 |
| `CommandChainExecutor` | ~147 | 调度执行：`executeDirect(...)`、`executeApprovedChain(...)`（daemon 线程 `MCAI-Chain-<id>`）、`runOnServerThread(...)`；常量 `MAX_CHAIN_INTERVAL=10`；内嵌 `@FunctionalInterface CommandRunner` | 是 |
| `ApprovalNotifier` | ~150 | 广播与 UI：`notifyPendingCommand(...)` / `notifyPendingChain(...)`，组装可点击的 `[批准]` / `[拒绝]` / `[取消]` 与超时提示 | 是 |

**CommandSafetyChecker**：构造时解析配置（`strictMode` / `requireApprovalCommands` / `safeCommands`）。门面在每次判定前用当前 `ModConfig` 重建实例，因此热重载立即生效。

- 常量：`FORBIDDEN_ROOTS`（`ai`, `aikb`, `aiwiki`, `aiquery`, `aiaccept`, `aireject`, `aicancel`, `aireload`, `airesetprompts`, `aitest`, `aicheck`, `aiscore`, `aikill`, `aicontrol`, `aidebug`, `aipersona`, `aireview`）、`DEFAULT_SAFE_COMMANDS`（`help`, `list`, `seed`, `locate`, `version`, `data get`）、`MAX_RULE_DEPTH=2`。
- `needsApproval` 判定顺序：空命令 → 审批；`requireApprovalCommands` 命中根 → 审批；非严格模式 → 放行；单 token 规则精确匹配根 → 放行；双 token 规则精确匹配「根 + 第一个参数」→ 放行；其余 → 审批。
- 白名单格式校验：`isValidRule(rule)` 只接受 1-2 个 token、每个 token 匹配 `[a-z0-9_-]+`；非法规则在解析时丢弃并告警。
- `getSafeRoots()` / `getSafeSubCommands()` 返回解析结果，供测试与诊断使用。

**CommandApprovalManager**：`nextId()` 分配全局唯一 ID；`registerCommand(...)` / `registerChain(...)` 写入映射并建立玩家索引；查询方法 `getCommand` / `getChain` / `isPending` / `pendingIdsOf` / `totalPendingCount` / `commandsOf` / `allCommands` / `chainsOf` / `allChains`（结果均按 `createdAt` 排序）。

**`resolve(long id, String result)` 是唯一的清理入口**：先尝试单命令，再尝试命令链；两者都会移除 ID、移除玩家索引并完成 future，命令链额外在 `executing` 时中断执行线程。超时、拒绝、断连、取消四条竞态路径全部经此方法，确保不残留悬挂状态。辅助方法：`removeCommand` / `removeChain`（仅移除占位与索引、不改 future，供批准路径使用）、静态 `completeQuietly` / `interruptChain`、`cleanupPlayer(UUID)`（断线，文案 `[Approval cancelled] Requester disconnected`）、`cancelAll(UUID, String)`（玩家主动取消）。

**CommandChainExecutor**：`executeDirect(...)` 在调用线程顺序执行（无需审批的场景）；`executeApprovedChain(...)` 在 `MCAI-Chain-<id>` daemon 线程执行并把汇总写入 `chain.future`，可被 `interruptChain` 中断；`runOnServerThread(...)` 把单条命令投递到服务端线程执行，广播执行回执、写聊天日志，并等待 `commandExecTimeoutSeconds`。真实执行通过 `CommandRunner` 回调 `CommandExecutionService.executeWithContext(...)` 完成（决定使用请求者还是控制台身份）。

**ApprovalNotifier**：把待审批项广播给全服与管理员，给请求者发送 `[取消]`，给管理员发送 `[批准] [拒绝] [取消]`，超时提示使用**配置的分钟数**（`mcai.cmd.hover.timeout`）。

**PendingCommand / PendingChain 内部类**（仍保留在 `CommandExecutionService` 中，字段未变）：

- `PendingCommand`：`id`、`requesterId`、`requesterName`、`command`、`createdAt`、`future`、**requesterLevel / requesterPos / requesterRot**（执行时使用请求者上下文，而非管理员上下文）。
- `PendingChain`：`id`、`requesterId`、`requesterName`、`commands`、`intervalSeconds`、`createdAt`、`future`、`executing`（`volatile`）、`executionThread`（`volatile`）。

**executeCommand(command, player) 完整流程**：

```
1. normalizeCommand(command) — 去除开头所有 /
2. 空命令 → 直接返回 "§c命令不能为空"（绝不进入审批或执行）
3. safetyChecker().isForbidden(command) → 拒绝 "forbidden: mod internal command"
4. player != null 且 needsApproval(command)?
   ├─ Yes → approvals.registerCommand(...) → notifier.notifyPendingCommand(...)
   │        future.get(approvalTimeoutMinutes(), MINUTES)
   │        超时 → approvals.resolve(id, 超时文案) → 返回 "mcai.cmd.exec.timeout"
   │        完成 → 返回执行结果
   └─ No → chainExecutor.runOnServerThread(...)
            server.execute() 主线程执行 executeAsOp(OWNER 权限, 请求者/控制台上下文)
            广播执行结果 + 写聊天日志
            等待 commandExecTimeoutSeconds（默认 30 秒）
```

> 控制台（`player == null`）不进入审批分支，直接执行；审批判定仅对玩家请求生效。

**审批超时统一**：包内静态方法 `approvalTimeoutMinutes(ModConfig)` 是单命令与命令链**唯一**的超时来源（`getApprovalTimeoutMinutes()`，默认 10 分钟，范围 1-60），取代原先硬编码的 `future.get(3, TimeUnit.MINUTES)`。

**approveCommand(admin, id)**：`removeCommand(id)` 后使用**请求者上下文**（requesterLevel / requesterPos / requesterRot）执行，再 `completeQuietly(future, result)`。

**rejectCommand(admin, id)**：`removeCommand(id)` 后以 `[Approval rejected] ...` 完成 future。

**submitChain(commands, interval, player)**：校验链非空、`maxChainCommands`、`interval` 在 0-`MAX_CHAIN_INTERVAL`、禁止命令与空命令；链中任一命令需要审批则整链作为**一个审批单元**（`registerChain` + `notifyPendingChain` + 配置超时 + `resolve` 清理），否则 `executeDirect(...)`。

**approveChain / rejectChain**：批准时 `removeChain(id)`，通过私有的 `findPlayerById(requesterId, server)` 找请求者（已离线则以控制台身份执行）后调用 `executeApprovedChain(...)`；拒绝时经 `resolve(id, "[审批拒绝] ...")` 统一清理。

**玩家取消机制**：
- `/aicancel <id>` — 取消指定命令/链（只能取消自己的）
- `/aicancel` — 取消最近一条（按 `createdAt` 时间戳排序）
- `/aicancel all` — 取消全部（`CommandApprovalManager.cancelAll`）
- 全部经 `resolve(...)` 完成，执行中命令链会 interrupt 执行线程

**cleanupPlayer(uuid)**：委托 `CommandApprovalManager.cleanupPlayer(uuid)`，清理该玩家全部待审批项并释放索引。

**静态工具**：`isAdminOrConsole(CommandSourceStack)`、`isAdmin(ServerPlayer, MinecraftServer)`、`findPlayerByName(String, MinecraftServer)`；私有 `findPlayerById(UUID, MinecraftServer)`。

**executeAsOp() 权限注入**（26.3 起改用链式 API，`CommandSourceStack` 构造函数签名已移除 textName/displayName 参数）：
```java
var src = server.createCommandSourceStack()
        .withSource(commandOutput)                 // 收集命令输出
        .withPermission(LevelBasedPermissionSet.OWNER)  // OP 5 级权限
        .withPosition(pos)  // 可选
        .withRotation(rot)  // 可选
        .withLevel(level);  // 可选
```

26.4 的 `Commands` 不再公开 `getDispatcher()`。`executeAsOp()` 通过 `parseBox()` 和 `ParseContext.of(src)` 解析命令，先调用 `unpack()` 保留语法错误，再用 `Commands.performCommand()` 进入原版执行流程。自定义 `CommandSource` 收集反馈，结果回调让原版捕获的执行失败仍计入命令链失败数；请求者上下文、审批和调度入口不变。

#### 3.3.3 ToolDispatcher.java

**文件**: [ToolDispatcher.java](./src/main/java/com/example/mcai/handler/ToolDispatcher.java)

**职责**：AI 工具调用的分发路由器。约 310 行。

**两种分发模式**：

| 方法 | 调用者 | 命令执行方式 |
|---|---|---|
| `dispatch(toolCalls, player)` | 玩家触发的 AI 对话 | 走审批流程（cmdExec.executeCommand） |
| `dispatchConsole(toolCalls)` | 控制台触发的 AI 对话 | 统一走 cmdExec.executeCommand / submitChain（player=null，跳过审批，全服广播+写入 chatLog） |

**工具分发 switch-case**：

```java
switch (tc.name) {
    case "search_knowledge_base"    → searchProvider.search(query, 10)
    case "execute_minecraft_command" → cmdExec.executeCommand(normalizeCommand(command), player)
    case "execute_command_chain"   → cmdExec.submitChain(commands, interval, player)
    case "get_server_status"       → getServerStatus(player)
    case "get_game_rules"          → getGameRules(player)
    case "get_debug_info"          → getDebugInfo(player)
    case "get_installed_mods"      → FabricLoader.getAllMods()
    case "get_player_effects"      → player.getActiveEffects()
    case "get_player_advancements" → player.getAdvancements()
    case "get_player_inventory"    → player.getInventory()
    default → "未知工具: " + tc.name
}
```

**dispatchConsole 特殊处理**：控制台无法获取玩家相关信息（药水效果、进度、物品栏），返回友好提示。

**formatSearchResult(SearchResult result)**：将搜索结果格式化为 AI 可读文本，错误信息原样返回（如 `[wiki] 搜索失败: HTTP 503`）。

**参数解析**：使用 Gson 从 JSON 字符串中解析 `query` / `command` / `commands[]` / `interval` 等字段，解析失败返回空值并记录 warn 日志。

#### 3.3.4 CommandRegistry.java

**文件**: [CommandRegistry.java](./src/main/java/com/example/mcai/handler/CommandRegistry.java)

**职责**：注册所有玩家可调用的 `/ai*` 子命令。约 570 行。

26.4 命令树要求参数、权限声明和建议提供器可序列化。文本、索引和审批 ID 分别使用 `StringArgument`、`IntegerArgument` 和 `LongArgument`；动态建议用 `SuggestionProviders.serverOnly()`。`AdminCommandAccess` 用原版 `PermissionProviderCheck` 为管理员命令声明最低 1 级 OP 权限，执行时继续校验 OP 名单或控制台身份，`/aitest` 仍只允许 OP 玩家执行。

**完整命令列表**：

| 命令 | 权限 | 说明 |
|---|---|---|
| `/ai <消息>` | 所有人 | AI 对话（等价于前缀触发） |
| `/aikb <query>` | 管理员/控制台 | 直接搜索 Wiki（返回 7 条，异步执行） |
| `/aiquery` | 管理员/控制台 | 查看待审批命令/命令链列表 |
| `/aiaccept <id>` | 管理员（仅玩家） | 批准命令/命令链（先尝试单命令，再尝试链） |
| `/aireject <id>` | 管理员（仅玩家） | 拒绝命令/命令链（先尝试单命令，再尝试链） |
| `/aicancel [id/all]` | 所有人 | 取消自己的待审批命令（支持三种模式） |
| `/aireload` | 管理员/控制台 | 热重载配置（等同于 `chatHandler.reloadAll()`） |
| `/airesetprompts` | 管理员/控制台 | 重置 system/review prompt 为默认 + 自动 reload |
| `/aikill` | 管理员/控制台 | 杀掉所有 AI 工作线程并重建 |
| `/aicontrol [chat/review] [on/off]` | 管理员/控制台 | 对话/审查开关（无参数显示当前状态） |
| `/aidebug [start/stop/show/list/clear]` | 管理员/控制台 | AI 交互调试 |
| `/aiscore` | 所有人 | 查看自己的行为分及阈值说明 |
| `/aitest <子命令>` | OP | 测试命令（score/penalty/reset/set/review/chatlog） |
| `/aipersona [list/set/view/reload/current]` | 管理员/控制台 | 人格管理（list 支持点击选择和 hover 预览） |

**审批 ID 自动补全**：`pendingIdSuggestions` 为 `/aiaccept` `/aireject` `/aicancel` 提供 Tab 补全，显示命令名/命令链信息（管理员看全部，普通玩家只看自己的）。

**`/aikb` 异步实现**：通过 `SearchRouter.getExecutor()` 线程池异步执行，避免阻塞主线程。

#### 3.3.5 ChatLog.java

**文件**: [ChatLog.java](./src/main/java/com/example/mcai/handler/ChatLog.java)

轻量级聊天记录存储，最多 50 条，带脏标记缓存。

```
数据结构：LinkedList<String> log  (最多 50 条)
         volatile cachedPeek / dirty  (脏标记缓存)

add(name, message) → 同步写入，加时间戳，管理员消息加 [管理员] 前缀
peek()             → 返回完整聊天记录字符串（脏标记机制避免重复 join）
clear()            → 清空（进入新世界时调用 / 审查后调用）
size()             → 当前记录数
```

#### 3.3.6 ThinkingAnimation.java

**文件**: [ThinkingAnimation.java](./src/main/java/com/example/mcai/handler/ThinkingAnimation.java)

"思考中"动画发送器。使用 `ClientboundSetActionBarTextPacket` 在玩家 Action Bar 显示动态效果。

```
动画帧（每 400ms 切换）:
  ▌▌▌▌ → ▌▌▌▌ → ▌▌▌▌ → ▌▌▌▌
  颜色深浅交替（§7/§8）营造动态感

start(player, server) → 启动定时任务（保存 playerId → task 映射）
stop(playerId)        → 取消定时任务
done(player)         → 清除 Action Bar（发送空的 ActionBar 包）
```

#### 3.3.7 PlayerContextBuilder.java

**文件**: [PlayerContextBuilder.java](./src/main/java/com/example/mcai/handler/PlayerContextBuilder.java)

构建 AI 调用时的玩家上下文信息（纯字符串拼接）。

输出格式：
```
版本: <MC 版本> | 在线(x/y): [玩家列表] | <游戏时间> | <难度>
说话者: <玩家名> | 坐标: [x y z] | 朝向: <方向> | 维度: <namespace> | HP: x.x | 饱食度: x | 模式: <gamemode> | 等级: x | 进度: done/total
```

**`formatGameTime(ticks)`** — 将 Minecraft ticks 转换为可读时间：`第N天 H:MM AM/PM (tick=N)`。

#### 3.3.8 PersonaManager.java

**文件**: [PersonaManager.java](./src/main/java/com/example/mcai/handler/PersonaManager.java)

**职责**：AI 人格管理子系统，从 JSON 文件加载人格定义，支持多语言翻译。约 390 行。

**内置人格**：

| 类别 | 人格 ID | 名称 |
|---|---|---|
| 通用人格 | `tsundere`, `pirate`, `chuuni`, `gentle` | 傲娇、海盗、中二病、温柔 |
| 游戏人格 | `villager`, `piglin`, `ender_dragon`, `creeper` | 村民、猪灵、末影龙、苦力怕 |

**DEFAULT_PERSONA**：特殊人格 record，content 为 null（i18n 类型），注入时跳过。

**数据结构**：
- `PersonaRecord` — 人格记录（id, name, summary, content, i18n, translations）
- `PersonaTranslation` — 单语言翻译条目（name, summary, content）

**人格 JSON 格式**：
```json
{
  "id": "tsundere",
  "name": "傲娇",
  "summary": "表面冷漠实则关心",
  "content": "你是一个傲娇角色...",
  "translations": {
    "en_us": {
      "name": "Tsundere",
      "summary": "Cold outside, warm inside",
      "content": "You are a tsundere character..."
    }
  }
}
```

**加载流程**：
1. 构造时从 JAR 资源目录提取内置 JSON 到 `config/mcai/personas/`（不覆盖已有文件）
2. 清理旧版 `.txt` 人格文件（迁移）
3. `refreshPersonaList()` 扫描目录下所有 `.json` 文件（按文件名字母序排序）
4. 校验：必填字段 `id`, `name`, `content`；id 包含 `/` `\` `..` 拒绝加载
5. 重复 ID（按文件名字母序先到先得），后续跳过并记录警告

**`refreshPersonaList()` 输出统计**：
- 总文件数、成功加载数、失败数
- 重复 ID 列表（`id (in filename.json)`）
- 失败文件列表

**多语言解析**：
- `resolveEffectiveLanguage()` — 优先使用 config 的 `personaLanguage`，否则客户端跟随游戏语言（反射调用 `Minecraft.getInstance().getLanguageManager().getSelected()`）
- 回退链：翻译字段 → 顶层默认字段

**`getPersonaContent(id)`**：返回指定人格在生效语言下的 content，`default` 或不存在返回 null。

#### 3.3.9 AIDebugLogger.java

**文件**: [AIDebugLogger.java](./src/main/java/com/example/mcai/handler/AIDebugLogger.java)

AI 交互全流程调试记录器。写入文件 + 内存会话追踪。

**文件输出**：`config/mcai/debug/ai_debug_YYYY-MM-DD_HH-mm-ss.log`

**内存会话**：最多保留 5 个 `DebugSession`（sessionId, playerName, query, thinking, toolCalls[], response）。

**API**：

| 方法 | 说明 |
|---|---|
| `start()` / `stop()` | 开启/关闭调试日志；stop 重置 enabled 标志 + 关闭 BufferedWriter |
| `startSession(name, query)` / `endSession()` | 标记一轮 AI 对话 |
| `logQuery(pname, query)` | 记录玩家查询 |
| `logThinking(reasoning)` | 记录 AI 思考过程 |
| `logToolCall(name, args)` / `logToolResult(name, result)` | 记录工具调用 |
| `logAIResponse(content)` | 记录最终回复 |
| `logError(context, error)` | 记录错误 |
| `logInfo(msg)` | 记录信息 |
| `getLastSession()` / `getSession(id)` | 查询单个历史会话 |
| `getLastSessions(n)` | 查询最近 n 个会话 |
| `getCurrentLogFile()` | 当前日志文件路径 |

**DebugSession 内部类**：
- `List<ToolCallRecord> toolCalls` — 工具调用记录（name, arguments, result）

---

### 3.4 行为审查系统：behavior/

#### 3.4.1 ChatReviewSystem.java

**文件**: [ChatReviewSystem.java](./src/main/java/com/example/mcai/behavior/ChatReviewSystem.java)

**职责**：审查子系统的调度与编排器。仅专用服务器上启用。约 147 行。

**调度逻辑**：
```java
// 默认 30 分钟周期
reviewScheduler.scheduleAtFixedRate(this::runReview, interval, interval, TimeUnit.MINUTES);
```

**runReview() 完整流程**：
```
1. reviewEnabled 开关检查
2. reviewInProgress.compareAndSet(false, true) —— 防重复执行
3. reviewEngine.run() —— 执行 AI 审查（返回 Component 状态消息）
4. 捕获异常 → 设置 lastReviewStatus
5. 最终 reviewInProgress.set(false)
```

**reloadConfig(ModConfig)**：热重载配置引用 + 间隔变化时重新调度。

**triggerManualReview(notifier)**：手动触发审查，可指定通知者。

**executeApprovedAction(item)**：在 `server.execute()` 主线程执行踢出操作，同时记录 PenaltyEvent。

**构造链**：
```java
this.penaltyHistory = new PenaltyHistory(config);
this.approvalQueue = new AdminApprovalQueue(reviewScheduler, this::executeApprovedAction);
this.reviewEngine = new ReviewEngine(mod, tracker, penaltyHistory, approvalQueue);
this.cmdReg = new ReviewCommandRegistry(this, approvalQueue, reviewEngine);
```

#### 3.4.2 ReviewEngine.java

**文件**: [ReviewEngine.java](./src/main/java/com/example/mcai/behavior/ReviewEngine.java)

**职责**：AI 审查引擎 —— 读取聊天记录、调用审查模型、解析违规、执行处罚。约 167 行。

**run() 方法核心逻辑**：

```
1. penaltyHistory.advanceCycle() —— 进入新审查周期
2. chatLog.peek() —— 获取聊天记录快照，空则返回
3. 构建 roster：
   - 在线玩家列表（标记管理员）
   - === CHAT LOG START/END === 包裹的聊天记录
   - penaltyHistory.getJson() 历史处罚
4. reviewClient.chatSimpleFull(messages) —— AI 审查调用（单轮，无工具）
5. saveReviewFiles() —— 保存原始响应和思考过程到磁盘（>100KB 自动分片）
6. parseViolations(response) —— 解析违规 JSON
7. 若 AI 返回非 JSON，自动 retry 一次（加严格提示）
8. 无违规 → chatLog.clear() + recoverScores() + penaltyHistory.save/purgeOld()
9. 有违规：
   a. 遍历每个 PlayerViolation
   b. 跳过不在线玩家和管理员
   c. 检查 cumulative severity（单玩家多违规累积不超过红牌阈值）
   d. tracker.addScore(uuid, severity) —— 扣分
   e. 根据分数阈值分级执行：
      - newScore <= 红牌阈值 → AdminApprovalQueue.addItem()（超时自动批准）
      - newScore <= 黄牌阈值 → 广播警告
      - 否则 → 仅记录扣分
   f. chatLog.clear() + recoverScores() + penaltyHistory.save/purgeOld()
```

**PlayerViolation JSON 格式**：
```json
{
  "violations": [
    {
      "player_name": "Notch",
      "description": "在聊天中发送垃圾信息",
      "severity": -20,
      "suggested_action": "warn"
    }
  ]
}
```

**parseViolations 严格校验**：
- 自动剥离 ```json ... ``` 代码块包裹
- player_name 正则 `[a-zA-Z0-9_]{3,16}`（合法 Minecraft 用户名）
- severity 强制分档：-10(轻微) / -20(中度) / -30(严重)
- suggested_action 严格白名单：none / warn / kick

**recoverScores()**：仅对非管理员在线玩家执行，调用 `tracker.tryRecover()`。

**saveReviewFiles()**：保存 `review_last_response.txt` 和 `review_last_reasoning.txt`，超过 100KB 自动分片为 `.1`, `.2`...

#### 3.4.3 PlayerBehaviorTracker.java

**文件**: [PlayerBehaviorTracker.java](./src/main/java/com/example/mcai/behavior/PlayerBehaviorTracker.java)

**职责**：玩家行为分数持久化存储。

**数据文件**：`config/mcai/scores.json`

**JSON 格式**：
```json
{
  "scores": {
    "uuid-string": -30
  },
  "lastRecoveryTime": {
    "uuid-string": 1700000000000
  }
}
```

**核心操作**：

| 方法 | 说明 |
|---|---|
| `getScore(uuid)` | 查询分数（默认 0） |
| `addScore(uuid, delta)` | 加/扣分（使用 `ConcurrentHashMap.compute` 原子操作），自动持久化 |
| `setScore(uuid, score)` | 直接设置分数 |
| `resetScore(uuid)` | 重置为 0 + 清除恢复时间 |
| `tryRecover(uuid)` | 检查是否到恢复周期，恢复分数（cap at 0，不会从负数恢复到正数） |
| `save()` / `saveImmediate()` | 持久化到磁盘 |

**并发性**：`ConcurrentHashMap<UUID, Integer>` scores + `ConcurrentHashMap<UUID, Long>` lastRecoveryTime。

**tryRecover() 恢复逻辑**：
```java
if (current >= 0) return; // 分数 >= 0 无需恢复
long intervalMs = config.getReviewIntervalMinutes() * 60_000L;
if (now - last >= intervalMs) {
    scores.compute(uuid, (id, existing) ->
        Math.min(existing + recoverAmount, 0)); // cap at 0
}
```

#### 3.4.4 AdminApprovalQueue.java

**文件**: [AdminApprovalQueue.java](./src/main/java/com/example/mcai/behavior/AdminApprovalQueue.java)

**职责**：红牌踢出的管理员审批队列。约 110 行。

**ApprovalItem 数据结构**：
- `id` — 自增 int（AtomicInteger nextId）
- `targetPlayerId`, `targetPlayerName` — 被踢出目标
- `action` — 目前固定 `"kick"`
- `reason` — 踢出原因（来自 AI 审查 description）
- `resolved` — `volatile boolean`，防止重复处理

**审批机制**：
- `addItem()` —— 创建审批条目，`scheduler.schedule()` 超时自动批准（调用 `onApproved` Consumer）
- `tryApprove(id)` / `tryReject(id)` —— 管理员手动批准/拒绝
- `tryResolve(item, approved)` —— synchronized(item) 确保每条目只 resolve 一次；resolve 成功后立即 `items.remove(item.id)`（防止已解决条目残留导致内存泄漏）
- resolve 后取消对应的 timeout ScheduledFuture

**与 CommandExecutionService 审批的区别**：

| 维度 | AdminApprovalQueue | CommandExecutionService |
|---|---|---|
| 触发来源 | AI 审查系统 | AI 工具调用 |
| 审批内容 | 踢出玩家 | 执行命令 |
| 审批者 | 管理员 | 管理员 |
| 超时行为 | **自动批准执行**（`approvalTimeoutMinutes`，默认 10 分钟） | 超时取消（同一 `approvalTimeoutMinutes`，命令与命令链共用） |
| ID 类型 | int（AtomicInteger） | long（AtomicLong） |
| 存储 | ConcurrentMap<Integer, ApprovalItem> | `CommandApprovalManager` 的 pendingById + pendingChains + pendingByPlayer |
| 执行方式 | Consumer<ApprovalItem> 回调 | future.complete(result) |

#### 3.4.5 PenaltyHistory.java

**文件**: [PenaltyHistory.java](./src/main/java/com/example/mcai/behavior/PenaltyHistory.java)

**职责**：处罚历史记录，供 AI 和管理员查看。

**数据文件**：`config/mcai/penalties.json`

**advanceCycle()**：每次审查前进一个周期计数器，用于处罚事件的 cycle 字段。

**getSummary()** — 给 AI 的中文文本摘要（注入到下一轮 system prompt）：
```
===== 最近行为审查处罚记录 =====
[5分钟前] Notch | 垃圾信息 | 扣20分 | 当前-30 | 黄牌
[30分钟前] Steve | 骂人 | 扣30分 | 当前-60 | 红牌(待审批)(审批ID:1)
```

**getJson()** — 给 AI 的 JSON 格式（供审查引擎避免重复处罚）。

**purgeOld()** — 清理超过 `maxReviewCycles`（默认 4 个周期）的旧记录。

**addEvent(PenaltyEvent)** — 添加处罚事件，自动触发 save()。

**reloadConfig(ModConfig)** — 热重载配置引用。

#### 3.4.6 ReviewCommandRegistry.java

**文件**: [ReviewCommandRegistry.java](./src/main/java/com/example/mcai/behavior/ReviewCommandRegistry.java)

`/aireview` 随专用服务器的命令树一同注册，执行和补全时才取得当前 `ChatReviewSystem`；审批 ID 使用 26.4 的 `IntegerArgument`，下界仍为 1：

| 子命令 | 权限 | 说明 |
|---|---|---|
| `/aireview` | 所有人 | 帮助信息 |
| `/aireview start` | 管理员/控制台 | 手动触发审查 |
| `/aireview approve <id>` | 管理员（仅玩家） | 批准红牌踢出 |
| `/aireview reject <id>` | 管理员（仅玩家） | 拒绝红牌踢出 |
| `/aireview last` | 管理员/控制台 | 查看上次审查的 AI 输出 |
| `/aireview last reasoning` | 管理员/控制台 | 查看上次审查的 AI 思考过程 |

**审批 ID 自动补全**：`getUnresolvedIds()` 返回所有未解决的审批条目。

#### 3.4.7 PenaltyEvent.java

**文件**: [PenaltyEvent.java](./src/main/java/com/example/mcai/behavior/PenaltyEvent.java)

处罚事件记录类：
```java
public enum PenaltyAction {
    SCORE_ONLY,    // 仅扣分
    WARN,          // 黄牌警告
    KICK,          // 红牌（审批中）
    KICK_EXECUTED  // 已踢出
}
```

**字段**：playerName, reason, severity, scoreAfter, action, approvalId, cycle, timestamp。

#### 3.4.8 PlayerViolation.java

**文件**: [PlayerViolation.java](./src/main/java/com/example/mcai/behavior/PlayerViolation.java)

AI 审查解析后的违规记录：`(playerName, description, severity, suggestedAction)`。

---

### 3.5 配置模块：config/

#### 3.5.1 ModConfig.java

**文件**: [ModConfig.java](./src/main/java/com/example/mcai/config/ModConfig.java)

**职责**：JSON 配置的加载、持久化、校验。约 648 行。

**配置文件路径**：运行时通过**延迟解析**的 `private static Path configPath()` 得到 `config/mcai/config.json`（`FabricLoader.getInstance().getConfigDir().resolve("mcai/config.json")`）。1.7.2 起不再使用静态 `CONFIG_PATH` 字段，因此在不含 Fabric 环境的单元测试里**仅仅加载 `ModConfig` 类不会触发 `FabricLoader`**。

**静态常量**：

| 常量 | 值 | 说明 |
|---|---|---|
| `DEFAULT_SAFE_COMMANDS` | `help, list, seed, locate, version, data get` | 严格模式默认白名单（仅无副作用的只读命令；已移除 `say` / `title` / `tell` / `msg` / `w` / `scoreboard` / `fetchprofile`） |
| `DEFAULT_REQUIRE_APPROVAL_COMMANDS` | `op, deop, ban, ban-ip, pardon, pardon-ip, kick, kill, damage, execute, stop, whitelist, save-all, reload` | 默认必须审批的命令根（取代原先散落的字面量） |

**加载入口**：

| 方法 | 说明 |
|---|---|
| `load()` | 委托 `load(configPath())` |
| `load(Path path)` | 1.7.2 新增的 public 重载：从指定路径读取 JSON → `new ModConfig()` 兜底 → `validate()`，供不依赖 `FabricLoader` 的测试使用 |

**Gson 序列化策略**：使用 `GSON_SAVE` 排除 `systemPrompt` / `systemPromptPath` / `reviewPromptPath` / `defaultSystemPrompt*` / `defaultReviewPrompt*` / `cachedSystemPrompt` / `cachedReviewPrompt`，避免提示词文件内容混入 config.json。

**配置项分组**：

##### AI 连接配置
| 字段 | 默认值 | 说明 |
|---|---|---|
| `apiEndpoint` | `https://api.deepseek.com` | AI API 端点 |
| `apiKey` | 空 | API Key |
| `model` | `deepseek-v4-flash` | 模型名 |
| `compatibilityMode` | false | 兼容模式（只传基础字段，适配 LM Studio 等） |

##### AI 参数
| 字段 | 默认值 | 范围 | 说明 |
|---|---|---|---|
| `triggerPrefix` | `!ai` | - | 聊天触发前缀 |
| `maxTokens` | 2048 | 256-8192 | 最大输出 token |
| `temperature` | 0.75 | 0.0-2.0 | 随机性 |
| `thinkingLevel` | 1 | 0-3 | 思考深度 |
| `contextMaxChars` | 20000 | 2000-100000 | 历史对话最大字符数 |
| `maxToolCalls` | 15 | 1-50 | 单次对话最大工具调用轮数 |

##### 行为控制
| 字段 | 默认值 | 说明 |
|---|---|---|
| `enableChatInterception` | true | 聊天拦截开关 |
| `enableCommandExecution` | true | 命令执行开关 |
| `strictMode` | true | 严格审批模式 |
| `requireApprovalCommands` | op, deop, ban, ban-ip... | 需要审批的命令根列表 |
| `safeCommands` | help, list, seed, locate, version, data get | 免审批的只读命令；规则限 1-2 个 token，每个匹配 `[a-z0-9_-]+` |
| `aiCooldownSeconds` | 60 | 非管理员冷却时间（秒） |
| `aiMaxConcurrent` | 3 | 非管理员最大并发数；**0 = 不限制**，负数按 0 处理，上限 1000 |
| `apiConnectTimeoutSeconds` | 10 | API 连接超时（秒） |
| `apiRequestTimeoutSeconds` | 60 | API 单次请求超时（秒） |
| `apiLoopTimeoutSeconds` | 300 | Tool-call 循环总超时（秒） |
| `commandExecTimeoutSeconds` | 30 | 单条 Minecraft 命令执行超时（秒） |
| `maxChainCommands` | 10 | 命令链最大条数 |

##### 审查系统
| 字段 | 默认值 | 说明 |
|---|---|---|
| `enableAutoReview` | true | 自动审查开关 |
| `reviewIntervalMinutes` | 30 | 审查周期 |
| `yellowCardThreshold` | -30 | 黄牌分数阈值 |
| `redCardThreshold` | -60 | 红牌分数阈值（必须 < 黄牌阈值） |
| `scoreRecoveryPerInterval` | 5 | 每周期分数恢复量 |
| `approvalTimeoutMinutes` | 10 | 审批超时（1-60 分钟）：命令、命令链与红牌踢出**共用** |
| `reviewApiEndpoint` | 空 → 跟随聊天系统 | 审查系统独立端点 |
| `reviewApiKey` | 空 → 跟随聊天系统 | 审查系统独立 Key |
| `reviewModel` | 空 → 跟随聊天系统 | 审查系统独立模型 |

##### 知识库
| 字段 | 默认值 | 说明 |
|---|---|---|
| `wikiLanguage` | `zh_cn` | Wiki 搜索语言（zh_cn / en_us） |

##### 人格系统
| 字段 | 默认值 | 说明 |
|---|---|---|
| `activePersona` | `default` | 当前激活的人格 |
| `personaLanguage` | 空 | 人格语言（空 = 跟随文件默认） |

##### 提示词
| 字段 | 默认值 | 说明 |
|---|---|---|
| `promptLanguage` | `zh_cn` | 内置提示词语言（zh_cn / en_us） |
| `systemPromptPath` | 空 | 自定义 system prompt 文件路径 |
| `reviewPromptPath` | 空 | 自定义 review prompt 文件路径 |

**校验规则（`validate()`）**：
- URL 格式检查、HTTP 警告、SSRF 风险警告
- 数值边界强制修正（temperature 0-2, maxTokens 256-8192 等）
- **`aiMaxConcurrent`：`< 0 → 0`（0 表示不限制），`> 1000 → 1000`**；不再把小于 1 的值强制为 1
- 列表默认值填充（requireApprovalCommands → `DEFAULT_REQUIRE_APPROVAL_COMMANDS`，safeCommands → `DEFAULT_SAFE_COMMANDS`）
- **`safeCommands` 格式校验**：`sanitizeSafeCommands()`（private）只保留 1-2 个 token、每个 token 匹配 `[a-z0-9_-]+` 的规则，非法规则丢弃并告警；若一条都不剩则回退到 `DEFAULT_SAFE_COMMANDS` 并告警
- 提示词语言必须是 zh_cn 或 en_us
- 红牌阈值必须严格小于黄牌阈值（`redCardThreshold = yellowCardThreshold - 30`）
- `activePersona` 和 `personaLanguage` null 回退

**提示词加载策略**：
- 优先使用外部文件（`systemPromptPath` 非空时）
- 否则使用文件名 `system_prompt.txt` / `review_prompt.txt`
- 文件不存在时自动写入内置默认内容
- `cachedSystemPrompt` / `cachedReviewPrompt` transient 缓存，reloadConfig 时 clearPromptCache()

**安全警告**：
- API 端点使用 HTTP 时警告（明文传输）
- API 端点指向 localhost/127.0.0.1/169.254.169.254 等时警告 SSRF 风险

**getReviewApiEndpoint() / getReviewApiKey() / getReviewModel()**：Effective getter，未配置时自动回退到聊天系统对应的配置。

**hasSeparateReviewModel()**：仅检查 reviewModel 是否非空，用于日志提示。

#### 3.5.2 PromptLoader.java

**文件**: [PromptLoader.java](./src/main/java/com/example/mcai/config/PromptLoader.java)

极简工具类，负责提示词文件的加载与重置。

```java
load(fileName, defaultContent)
  → 若文件存在且非空，返回文件内容
  → 否则写入默认内容到文件（供用户后续编辑），返回默认内容

reset(fileName, defaultContent)
  → 强制覆盖为默认内容（/airesetprompts 命令调用）
```

文件位于 `config/mcai/{fileName}`（相对 FabricLoader configDir）。

---

### 3.6 知识库模块：kb/

#### 3.6.1 SearchProvider.java

**文件**: [SearchProvider.java](./src/main/java/com/example/mcai/kb/SearchProvider.java)

搜索提供器抽象接口。当前仅 `WikiSearchProvider` 一个实现在线搜索 Minecraft Wiki。

```java
public interface SearchProvider {
    String name();                    // 提供器名称
    boolean isAvailable();            // 当前是否可用
    SearchResult search(String query, int maxResults);
    default String read(String title); // 读取完整条目（可选）
}
```

#### 3.6.2 SearchResult.java

**文件**: [SearchResult.java](./src/main/java/com/example/mcai/kb/SearchResult.java)

统一搜索结果格式：
```java
public class SearchResult {
    String provider;    // "wiki"
    List<Item> items;   // 搜索结果列表
    boolean offline;    // 是否离线搜索
    String error;       // 错误信息（非空表示搜索失败）
    
    public static class Item {
        String title, summary, url;
        double score;   // 相关度评分（1.0 起始，每排名 -0.1）
    }
}
```

工厂方法：`SearchResult.error(provider, error)`, `SearchResult.empty(provider, offline)`。

#### 3.6.3 SearchRouter.java

**文件**: [SearchRouter.java](./src/main/java/com/example/mcai/kb/SearchRouter.java)

**职责**：搜索路由器，异步调用 WikiSearchProvider，带并发限制、超时中断与可识别的失败结果。约 198 行。

**线程池与并发**：
- `ThreadPoolExecutor(core=0, max=16, 60s keepAlive, SynchronousQueue, AbortPolicy)`，daemon 线程名 `MCAI-SearchRouter`。
- 外层再用公平的 `Semaphore(4)`（`DEFAULT_MAX_CONCURRENT=4`）限制同时在途的 Wiki 调用数；`DEFAULT_MAX_THREADS=16` 是卡死线程的硬上限。
- core=0 + `SynchronousQueue`：空闲线程会被回收；全部繁忙时继续创建直到 16 个，超过上限直接拒绝（AbortPolicy），由 `guardedCall` 转成失败结果，而不是无限排队。

**失败语义**：私有 `Guarded<T>` + `Failure{TIMEOUT, REJECTED, ERROR, INTERRUPTED}` 把每次受保护调用包装为「有值」或「带失败原因」。

| 场景 | 处理 |
|---|---|
| `future.get(requestTimeoutMs)` 超时 | `future.cancel(true)` **中断在途 Wiki 任务**，返回 `Failure.TIMEOUT` |
| `Semaphore.tryAcquire()` 失败（并发上限） | `Failure.REJECTED`，不提交任务 |
| `RejectedExecutionException`（线程池饱和） | `Failure.REJECTED` |
| `ExecutionException` | `Failure.ERROR`（记录 cause） |
| 调用线程被中断 | `cancelQuietly(future)` 后**重新置位调用线程的中断标志**，返回 `Failure.INTERRUPTED` |

**search(query, maxResults)**：空 query 返回 `SearchResult.empty`；受保护调用失败时返回 `SearchResult.error(name(), ...)`（与「搜到 0 条」可区分，让上层放弃搜索并统一提示）；Wiki 自身返回 error 时原样返回、不丢弃；成功但 0 条返回 `SearchResult.empty`。

**read(title)**：同样走受保护调用；`TIMEOUT` 返回 `Wiki 读取超时: <title>`，其余失败返回 `Wiki 读取失败: <title>`。

**超时来源**：`ModConfig.wikiRequestTimeoutSeconds`（默认 8 秒）。

**构造函数**：

| 构造 | 说明 |
|---|---|
| `SearchRouter(ModConfig, SearchProvider)` | 生产路径，超时取配置 |
| `SearchRouter(SearchProvider, long requestTimeoutMs)` | 测试用，使用默认并发/线程上限 |
| `SearchRouter(SearchProvider, long, int maxConcurrent, int maxThreads)` | 1.7.2 新增 4 参测试构造，可自定义并发与线程上限 |

**shutdown()**：`executor.shutdown()` → 5 秒内未终止则 `shutdownNow()`；被中断时同样 `shutdownNow()` 并恢复中断标志。`getExecutor()` 供 `/aikb` 异步执行使用。

**⚠️ 重要**：线程池在 `SERVER_STOPPING` 时关闭，进入新世界时必须重建。`MCAIMod.reloadConfig()` 和 `SERVER_STARTED` 事件中都执行了重建。

#### 3.6.4 WikiSearchProvider.java

**文件**: [WikiSearchProvider.java](./src/main/java/com/example/mcai/kb/WikiSearchProvider.java)

通过 MediaWiki API 实现 Minecraft Wiki 在线搜索。约 183 行。

**API 端点**：
- 中文：`https://zh.minecraft.wiki/api.php`
- 英文：`https://minecraft.wiki/api.php`

**两步搜索流程**：
1. `action=query&list=search&srsearch=...&srlimit=N` — 全文搜索，获取标题和摘要片段
2. `action=query&prop=extracts&exintro=true&explaintext=true&titles=...` — 获取前 3 个条目的完整简介（enrich 结果）

**HTTP User-Agent**：`MCAI-Minecraft-Mod/<mod_version> (https://github.com/lll114514lll1919810lll/mcai_mod)`（运行时从 `FabricLoader` 读取当前 mod 版本，非 Fabric 测试环境回退为 `dev`）

**HTTP 超时**：连接 `wikiConnectTimeoutSeconds`（默认 5 秒），请求 `wikiRequestTimeoutSeconds`（默认 8 秒）。

**文本清洗**：
```java
// 1. strip HTML tag: <[^>]+>
// 2. 去除 Wiki 标记: [[]]{}|
// 3. HTML entity decode: &quot; &amp; &lt; &gt;
// 4. 压缩空白: \s+ → 空格
```

**fullTextSearch** 中的 score 算法：`1.0 - (items.size() * 0.1)` —— 按排名递减。

#### 3.6.5 KnowledgeBase —— 已移除

本地 JSON 知识库实现（`KnowledgeBase.java`，约 270 行）曾是离线兜底，但 `SearchRouter` 始终只使用 `WikiSearchProvider` 在线搜索，且该实现从未被主流程实例化。在 v1.7.1 中作为死代码删除，其单元测试 `KnowledgeBaseTest` 一并移除。`search_knowledge_base` 工具定义保留，仍由 `SearchRouter` 处理。

---

### 3.7 客户端模块：client/

#### 3.7.1 ModMenuIntegration.java

**文件**: [ModMenuIntegration.java](./src/main/java/com/example/mcai/client/ModMenuIntegration.java)

Mod Menu API 实现，提供配置屏幕工厂。标注 `@Environment(EnvType.CLIENT)` —— 仅客户端加载。

```java
implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> new MCAIConfigScreen(parent);
    }
}
```

#### 3.7.2 MCAIConfigScreen.java

**文件**: [MCAIConfigScreen.java](./src/main/java/com/example/mcai/client/config/MCAIConfigScreen.java)

**职责**：客户端 GUI 配置界面，直接读写 `config/mcai/config.json` 原始 JSON。

**UI 分组**：
1. **AI 连接** — endpoint, apiKey, model
2. **AI 参数** — triggerPrefix, maxTokens, temperature, context, thinkingLevel, maxToolCalls, 兼容模式, Wiki 语言
3. **行为控制** — 聊天拦截, 命令执行, 严格模式, 非管理员冷却/并发（新增 `mcai.config.max_concurrent` 字段与 `mcai.config.tip.max_concurrent` 提示，说明 0 = 不限制）
4. **审查系统** — 自动审查, 审查参数（周期/阈值/恢复量/超时）, 独立模型配置
5. **人格系统** — 当前人格, 人格语言
6. **提示词** — system/review prompt 文件路径, 提示词语言

**数字输入 + 提示辅助**：新增 `private EditBox nt(int x, int y, int val, String tooltipKey)`，在原有 `n(...)`（数字输入框）基础上附加 tooltip；审批超时与并发上限两个字段使用它。

**保存后自动执行 `/aireload`** — 通过 `minecraft.player.connection.sendCommand("aireload")` 通知服务器重载。

**MC 26.3 适配**：
- `canInterruptWithAnotherScreen() → true` — 允许被其他屏幕覆盖
- `Minecraft.setScreenAndShow()` — 替代已移除的 `Minecraft.setScreen()`

---

## 4. 核心类与函数说明

### 4.1 关键数据流向

#### 4.1.1 AI 对话请求 → 响应全链路

```
玩家发送 "!ai 给我一把钻石剑"
    │
    ▼
ChatHandler.registerChatInterceptor()
    ServerMessageEvents.ALLOW_CHAT_MESSAGE 拦截
    ├─ 检查 chatEnabled 开关
    ├─ checkPlayerCanUseAI() —— 限频检查（冷却 + 并发数）
    ├─ broadcastSystemMessage() —— 广播 AI 请求
    └─ chatLog.add() —— 记录到聊天日志
    │
    ▼
ChatHandler.handleAIQuery(player, "给我一把钻石剑")
    ├─ debugLogger.logQuery()
    ├─ 非管理员限频检查 + lastAICallTime/并发计数器更新
    ├─ history.computeIfAbsent() —— 获取玩家对话历史
    ├─ animation.start() —— 发送"思考中"动画
    ├─ lifecycleGate.capture() —— 捕获当前世界生命周期代号
    └─ aiExecutor.submit(() → ...) 并把 Future 登记进 inFlightRequests
        │
        ▼
    在线程池中:
        ├─ contextBuilder.build() —— 构建玩家上下文
        │   (版本/在线玩家/坐标/朝向/维度/HP/饱食度/模式/等级/进度)
        ├─ 组装 messages 列表（按顺序）：
        │   [1] system prompt (ModConfig.getSystemPrompt)
        │   [2] persona prompt (PersonaManager.getPersonaContent, 非 null 时注入)
        │   [3] 最近聊天记录 (chatLog.peek() + sanitizeChatLogForPrompt)
        │   [4] 处罚历史摘要 (PenaltyHistory.getSummary)
        │   [5] 历史对话 (按 contextMaxChars 截断)
        │   [6] user message (context + sanitizeForPrompt)
        │
        ▼
    OpenAIClient.chat(messages, toolExecutor)
        ├─ buildBaseRequestBody() —— 构建请求体
        │   (model/max_tokens/temperature/thinking/... 兼容模式只传 model)
        ├─ HTTP POST → AI API (/chat/completions)
        ├─ 若返回 tool_calls:
        │   ├─ parseToolCalls()
        │   ├─ 只保留 tool_call_request 消息 + reasoning_content
        │   ├─ toolExecutor.apply(toolCalls) → ToolDispatcher.dispatch()
        │   │   ├─ "execute_minecraft_command" → cmdExec.executeCommand()
        │   │   ├─ "search_knowledge_base" → searchRouter.search()
        │   │   └─ ...其他工具
        │   ├─ 工具结果（最多10条）追加到 messages
        │   └─ continue 循环
        ├─ 达到 maxToolCalls → 追加收敛消息 → 最终调用不带 tools
        └─ 返回最终文本响应 ApiResult.ok(content)
        │
        ▼
    server.execute() 主线程（回调内再次校验 isCurrent(lifecycle)；
    代号不匹配 → 整段丢弃：不广播、不写日志、不写历史）:
        ├─ animation.done()
        ├─ handleResponse() —— 安全检查（AI 回复不能以 / 开头）
        ├─ broadcastSystemMessage() —— 广播 AI 回复
        ├─ chatLog.add() —— 记录 AI 回复
        └─ 更新对话历史（trimHistoryByChars 自动截断）
```

#### 4.1.2 命令审批流程

```
AI: execute_minecraft_command("op Notch")
    │
    ▼
ToolDispatcher.dispatch() → CommandExecutionService.executeCommand()
    ├─ normalizeCommand() → "op Notch"
    └─ 空命令检查 → safetyChecker().isForbidden() → 通过
    │
    ▼
CommandSafetyChecker.needsApproval("op Notch")
    ├─ tokens = ["op", "notch"]
    ├─ requireApprovalCommands 命中根 "op" → true
    └─ return true
    │
    ▼
CommandApprovalManager.registerCommand(player, "op Notch")
    ├─ id = idGenerator.getAndIncrement()  — 全局唯一、单调递增、永不复用
    ├─ 创建 PendingCommand（含 requester 上下文）
    ├─ pendingById.put(id, pending)
    └─ pendingByPlayer 索引该 id
    │
    ▼
ApprovalNotifier.notifyPendingCommand(pending, server, timeoutMinutes)
    ├─ broadcastSystemMessage() —— 广播审批请求
    ├─ 记录聊天日志
    ├─ 给请求者发送 [取消] 点击按钮
    └─ 给所有管理员发送 [批准] [拒绝] [取消] 点击按钮 + 超时提示
    │
    ▼
future.get(approvalTimeoutMinutes(), MINUTES) 等待（取自配置，默认 10 分钟）
    │
    ├─ 管理员 /aiaccept <id>
    │   └─ approveCommand() → removeCommand(id)
    │       → executeAsOp(OWNER 权限, **请求者上下文**) → completeQuietly(future, result)
    │
    ├─ 管理员 /aireject <id>
    │   └─ rejectCommand() → removeCommand(id) → future.complete("[Approval rejected] ...")
    │
    ├─ 玩家 /aicancel <id>
    │   └─ cancelByPlayer() → approvals.resolve(id, "[玩家取消] ...")
    │
    ├─ 玩家断开
    │   └─ approvals.cleanupPlayer(uuid) → resolve(id, "[Approval cancelled] ...")
    │
    └─ 超时
        └─ future.get() 抛 TimeoutException → approvals.resolve(id, 超时文案)
            → 返回 "mcai.cmd.exec.timeout"
    │
    ▼
原始请求线程从 future.get() 返回 → 继续 AI 对话循环

> `resolve(id, result)` 是唯一清理入口：移除 ID、移除玩家索引、完成 future，
> 命令链额外中断执行线程。超时 / 拒绝 / 取消 / 断连四路竞态因此只产生一个结果，
> 且不残留任何悬挂状态。
```

#### 4.1.3 行为审查周期

```
ChatReviewSystem (MCAI-Review 线程)
    scheduleAtFixedRate(30min)
    │
    ▼
runReview()
    ├─ reviewEnabled 检查
    ├─ reviewInProgress.compareAndSet(false, true)
    │
    ▼
ReviewEngine.run()
    ├─ penaltyHistory.advanceCycle() —— 周期 +1
    ├─ chatLog.peek() —— 获取聊天记录快照，空则跳过
    ├─ 构建 roster（在线玩家 + 标记管理员 + 聊天记录 + 历史处罚 JSON）
    ├─ reviewClient.chatSimpleFull(messages) —— 单轮调用（无工具）
    │   ├─ 审查模型独立配置（空则跟随聊天系统）
    │   └─ 返回 content + reasoningContent
    ├─ saveReviewFiles() —— 保存原始响应 + 思考过程（>100KB 分片）
    │
    ├─ AI 返回 {"violations": [...]}
    │   ├─ parseViolations() ——
    │   │   a. 剥离 ```json ``` 代码块包裹
    │   │   b. player_name 正则 [a-zA-Z0-9_]{3,16} 校验
    │   │   c. severity 强制分档：-10/-20/-30
    │   │   d. suggested_action 白名单：none/warn/kick
    │   │
    │   ├─ AI 返回非 JSON → retry 一次（加严格提示）
    │   │
    │   ├─ 无违规：
    │   │   ├─ chatLog.clear() + recoverScores()
    │   │   ├─ penaltyHistory.save() + purgeOld()
    │   │   └─ 返回 "无违规" 状态消息
    │   │
    │   └─ 有违规：
    │       ├─ 遍历 PlayerViolation
    │       │   ├─ 跳过不在线玩家和管理员
    │       │   ├─ 累积同一玩家 severity（不超过红牌阈值）
    │       │   └─ tracker.addScore(uuid, severity)
    │       │
    │       ├─ newScore ≤ 红牌阈值
    │       │   └─ approvalQueue.addItem() → AdminApprovalQueue
    │       │       ├─ 超时自动批准（默认 10 分钟）
    │       │       ├─ /aireview approve <id> 手动批准
    │       │       └─ /aireview reject <id> 手动拒绝
    │       │
    │       ├─ newScore ≤ 黄牌阈值
    │       │   └─ 广播警告 + PenaltyHistory 记录
    │       │
    │       ├─ chatLog.clear() + recoverScores()
    │       └─ penaltyHistory.save() + purgeOld()
```

#### 4.1.4 玩家取消命令流程

```
玩家: /aicancel              (无参数 → 取消最近一条)
  └─ CommandRegistry.createCancelCommand()
      └─ cmdExec.cancelLatestByPlayer(player)
          ├─ approvals.pendingIdsOf(uuid) 获取该玩家所有待审批 ID
          ├─ 遍历 pendingById / pendingChains 找 createdAt 最大的
          └─ cancelByPlayer(player, id)

玩家: /aicancel 123          (指定 ID)
  └─ cmdExec.cancelByPlayer(player, 123)
      ├─ approvals.getCommand(id) → 单命令
      │   ├─ 校验 requesterId.equals(player.getUUID())
      │   └─ approvals.resolve(id, "[玩家取消] ...")
      │       （移除 ID + 玩家索引 + complete future）
      │
      └─ approvals.getChain(id) → 命令链
          ├─ 同上权限校验
          └─ approvals.resolve(id, "[玩家取消] ...")
              （额外中断执行线程 chain.executionThread.interrupt()）

玩家: /aicancel all           (取消全部)
  └─ cmdExec.cancelAllByPlayer(player)
      └─ approvals.cancelAll(uuid, "[玩家取消] ...")
          — 遍历该玩家所有待审批 ID 逐个 resolve，并清空玩家索引
```

#### 4.1.5 配置热重载链路

```
启动阶段: MCAIMod.startConfigWatcher()
  ├─ WatchService 监听 config/mcai/ 目录
  ├─ 2 秒防抖 + 500ms 延迟 doReload
  └─ 兜底：每 5 秒轮询文件修改时间戳

触发: config.json 被外部编辑器保存
  ├─ WatchService.take() → 检测到 ENTRY_MODIFY
  ├─ 500ms 后 schedule(doReload)
  ├─ 2 秒防抖判断 doReload
  └─ server.execute() → 主线程安全执行 reloadConfig()

reloadConfig() 执行链:
  1. config = ModConfig.load()          — 重新解析 config.json + validate()
  2. config.clearPromptCache()           — 清除 cachedSystem/cachedReviewPrompt
  3. config.getSystemPrompt()            — 触发 PromptLoader.load (可能重建文件)
  4. config.getReviewPrompt()
  5. aiClient = new OpenAIClient(config) — 重建聊天系统 AI 客户端
  6. reviewClient = new OpenAIClient(config, reviewEndpoint, reviewKey, reviewModel)
  7. searchRouter.shutdown() + 重建      — 关闭旧线程池，创建新 ThreadPoolExecutor(0-16, SynchronousQueue) + Semaphore(4)
  8. toolDispatcher = new ToolDispatcher(searchRouter, cmdExec, this)
  9. chatHandler.setToolDispatcher(td)    — 更新 volatile 引用（避免 ChatHandler 持有旧 ToolDispatcher）
  10. chatReviewSystem.reloadConfig()    — 间隔变化时重建调度器
  11. personaManager.refreshPersonaList() — 重新扫描 personas/*.json
  12. 校验 activePersona 是否仍有效
      └─ 无效 → config.setActivePersona("default") + config.save()
```

---

## 5. 依赖关系图

### 5.1 模块依赖矩阵

```
                    api.OpenAIClient
                    api.ApiResult
                        ▲
                        │
    ┌───────────────────┼────────────────────┐
    │                   │                    │
handler.ChatHandler  behavior.ReviewEngine  handler.ChatHandler.handleConsoleAIQuery
    │                   │                    │
    │            handler.ToolDispatcher ◄─────┘
    │                   │
    │       ┌──────────┼──────────┐
    │       ▼          ▼          ▼
    │  CommandExecutionService  kb.SearchRouter  (其他 8 个工具)
    │       │  （门面）
    │       ├─► CommandSafetyChecker   (纯逻辑，无 MC 依赖)
    │       ├─► CommandApprovalManager (全局 ID + resolve 统一清理)
    │       ├─► CommandChainExecutor   (执行调度)
    │       └─► ApprovalNotifier       (广播 + 按钮)
    │
    │  ChatHandler ──► AiLifecycleGate (旧世界回调隔离)
    │
    │  behavior.AdminApprovalQueue (红牌审批独立于此)
    │
    ├─ behavior.ChatReviewSystem ──► behavior.ReviewEngine
    │         │                          │
    │         ├─ behavior.PlayerBehaviorTracker
    │         ├─ behavior.PenaltyHistory
    │         └─ behavior.AdminApprovalQueue
    │
    └─ config.ModConfig ◄────────── 所有模块
          │
          ▼
    config.PromptLoader
```

### 5.2 关键类引用关系

```java
MCAIMod (单例服务定位器)
├── ModConfig config (volatile)
│   └── PromptLoader (static)
├── OpenAIClient aiClient (volatile)
│   └── 依赖 ModConfig 的 endpoint/key/model
├── OpenAIClient reviewClient (volatile)
├── SearchRouter searchRouter (volatile)
│   └── WikiSearchProvider (按 wikiLanguage 创建)
├── CommandExecutionService cmdExec (门面)
│   ├── CommandApprovalManager approvals
│   │   └── pendingById / pendingChains / pendingByPlayer / idGenerator
│   ├── CommandChainExecutor chainExecutor (回调 executeAsOp)
│   ├── ApprovalNotifier notifier
│   └── CommandSafetyChecker (每次判定按当前 config 重建，不长期持有)
├── AiLifecycleGate lifecycleGate (final; SERVER_STARTED / SERVER_STOPPING 中 advance())
├── ToolDispatcher toolDispatcher (volatile)
│   ├── searchRouter (SearchProvider 接口)
│   ├── cmdExec
│   └── MCAIMod
├── ChatHandler chatHandler
│   ├── chatLog
│   ├── animation (ThinkingAnimation)
│   ├── contextBuilder (PlayerContextBuilder)
│   ├── cmdExec
│   ├── toolDispatcher (volatile, setToolDispatcher 可更新)
│   ├── aiExecutor (ThreadPoolExecutor, 4~8 线程)
│   └── inFlightRequests + requestSeq (在途请求登记 / cancelInFlightRequests)
├── CommandRegistry cmdReg
│   ├── chatHandler
│   └── cmdExec
├── PersonaManager personaManager
├── ChatLog chatLog
├── ThinkingAnimation animation
├── PlayerContextBuilder contextBuilder
├── PlayerBehaviorTracker behaviorTracker (volatile)
├── ChatReviewSystem chatReviewSystem (volatile)
│   ├── PenaltyHistory penaltyHistory
│   ├── AdminApprovalQueue approvalQueue
│   └── ReviewEngine reviewEngine
├── AIDebugLogger debugLogger (final)
└── WatchService + ScheduledExecutorService (配置热重载)
```

### 5.3 线程池依赖关系

```
主线程 (server.execute)
  │
  ├─── MCAI-Worker (4~8 线程, daemon) ← ChatHandler.aiExecutor
  │     └── 内部调用 aiClient.chat() → HTTP 请求
  │          └── 调用 toolExecutor → ToolDispatcher → 同步执行
  │
  ├─── MCAI-SearchRouter (ThreadPoolExecutor 0-16, SynchronousQueue, daemon) ← SearchRouter.executor
  │     ├── Semaphore(4) 限制并发；超时 → future.cancel(true) 中断在途任务
  │     └── WikiSearchProvider.search() → HTTP 请求 (wikiRequestTimeoutSeconds, 默认 8s)
  │
  ├─── MCAI-UI (单线程 Scheduler, daemon) ← ThinkingAnimation.scheduler
  │     └── 定时发送 ActionBar 动画
  │
  ├─── MCAI-Review (单线程 Scheduler, daemon) ← ChatReviewSystem.reviewScheduler
  │     ├── scheduleAtFixedRate(runReview, interval) → ReviewEngine.run()
  │     └── AdminApprovalQueue timeout.schedule()
  │
  ├─── MCAI-ConfigWatcher (单线程 Scheduler, daemon) ← MCAIMod.watcherScheduler
  │     ├── WatchService.take() 循环
  │     └── 兜底轮询 scheduleAtFixedRate(5s)
  │
  └─── MCAI-Chain-{id} (临时线程, daemon) ← CommandChainExecutor.executeApprovedChain()
        └── 命令链执行, 可被 CommandApprovalManager.interruptChain() 取消
```

---

## 6. 事件生命周期

配置监视器使用两个守护线程：一个阻塞等待 `WatchService` 事件，另一个执行延迟重载与 5 秒兜底轮询。单人游戏重新进入世界时，若监视器已随上一个世界停止，则在 `SERVER_STARTED` 重新创建。



### 6.1 完整生命周期时序图

```
游戏启动 / 进入世界
  │
  ├─ Fabric Mod Loader 加载
  │   └─ MCAIMod.onInitialize() [◆ 只调用一次]
  │       ├─ ModConfig.load() → config/mcai/config.json
  │       ├─ PromptLoader.load() → system_prompt.txt / review_prompt.txt
  │       ├─ new SearchRouter(config, wikiProvider) → ThreadPoolExecutor(0-16, SynchronousQueue) + Semaphore(4)
  │       ├─ new OpenAIClient(config)
  │       ├─ new OpenAIClient(config, reviewEndpoint, reviewKey, reviewModel)
  │       ├─ new PersonaManager() → 提取内置 JSON + refreshPersonaList()
  │       ├─ new ChatLog() / ThinkingAnimation() / PlayerContextBuilder()
  │       ├─ new CommandExecutionService(this)
  │       ├─ new ToolDispatcher(searchRouter, cmdExec, this)
  │       ├─ new ChatHandler(...)
  │       ├─ new CommandRegistry(chatHandler, cmdExec)
  │       ├─ CommandRegistrationCallback → 注册 14 个 /ai* 命令，专用服额外注册 /aireview
  │       ├─ ServerPlayConnectionEvents.DISCONNECT → chatHandler.onPlayerDisconnect
  │       ├─ ServerLifecycleEvents.SERVER_STARTED → (待触发)
  │       ├─ ServerLifecycleEvents.SERVER_STOPPING → (待触发)
  │       ├─ chatHandler.registerChatInterceptor()
  │       ├─ startConfigWatcher() → WatchService + 兜底轮询
  │       └─ new PlayerBehaviorTracker(config) → scores.json load()
  │
  ├─ SERVER_STARTED 事件 [◆ 每次进入世界触发]
  │   ├─ lifecycleGate.advance() — 上一世界的在途 AI 请求全部失效
  │   ├─ chatHandler.cancelInFlightRequests() — 取消未完成的 AI 请求
  │   ├─ chatLog.clear() — 防止跨世界消息泄漏
  │   ├─ searchRouter.shutdown() + new SearchRouter(...) — 重建线程池
  │   ├─ new ToolDispatcher(searchRouter, cmdExec, this)
  │   ├─ chatHandler.setToolDispatcher(td)
  │   └─ 仅专用服务器:
  │       ├─ new ChatReviewSystem(this, behaviorTracker)
  │       └─ config.isEnableAutoReview() → chatReviewSystem.start()
  │
  │  ┌─────────────────── 游戏运行中 ───────────────────┐
  │  │                                                   │
  │  │  玩家输入 "!ai 给我一把钻石剑"                    │
  │  │    → ALLOW_CHAT_MESSAGE → chatHandler.handleAIQuery│
  │  │                                                   │
  │  │  定时: ChatReviewSystem.runReview() (30min)       │
  │  │                                                   │
  │  │  配置文件变更 → WatchService → reloadConfig()     │
  │  │                                                   │
  │  └───────────────────────────────────────────────────┘
  │
  └─ SERVER_STOPPING 事件 [◆ 每次退出世界触发]
      ├─ lifecycleGate.advance() — 旧世界的在途 AI 回复立即失效
      ├─ chatHandler.cancelInFlightRequests() — 取消全部在途 AI 请求
      ├─ chatReviewSystem.stop() → reviewScheduler.shutdown()
      ├─ behaviorTracker.saveImmediate() → scores.json 持久化
      ├─ debugLogger.stop() → 重置 enabled + 关闭 BufferedWriter
      ├─ watcherScheduler.shutdownNow() — 先关闭调度器
      ├─ configWatcher.close() — 再关闭 WatchService (顺序不能反!)
      └─ searchRouter.shutdown() → shutdownNow() 线程池
```

### 6.2 关键生命周期 Gotcha

| 问题 | 根因 | 解决方案 |
|---|---|---|
| 退出世界后再次进入，AI 搜索失败 | `onInitialize()` 只调用一次，SearchRouter 线程池在 SERVER_STOPPING 时被 shutdownNow() | **SERVER_STARTED 中重建 SearchRouter 和 ToolDispatcher** |
| ChatHandler 仍持有旧 ToolDispatcher | ChatHandler 构造时注入的 ToolDispatcher 引用在 reloadConfig 后未更新 | ToolDispatcher 字段改为 **volatile**，提供 `setToolDispatcher()` |
| Config Watcher 报 ClosedWatchServiceException | WatchService 在 Scheduler 之前关闭，take() 循环还在运行 | **先 shutdownNow() Scheduler，再 close() WatchService** |
| ChatLog 跨世界泄漏 | ChatLog 是长生命周期单例，退出世界时未清空 | SERVER_STARTED 中 chatLog.clear() |
| AIDebugLogger 静默失败 | enabled 标志未在 SERVER_STOPPING 重置，BufferedWriter 泄漏 | SERVER_STOPPING 中 debugLogger.stop() |
| Reload 后 /aikb 还是旧 SearchRouter | CommandRegistry 直接引用 ChatHandler，而 ChatHandler 需要同步 | reloadConfig 同时重建 ToolDispatcher + setToolDispatcher |
| 旧世界的 AI 回复写入新世界 | AI 请求可能跨世界返回，回调缺少生命周期校验 | **AiLifecycleGate**：提交时 `capture()`，写回前 `isCurrent()`（worker 线程 + `server.execute` 回调各校验一次）；`SERVER_STARTED` / `SERVER_STOPPING` 均 `advance()` 并 `cancelInFlightRequests()` |
| 严格模式白名单前缀绕过（`data getevil`） | 旧实现用 `command.toLowerCase().startsWith(safe)` 匹配 | 改为 `CommandSafetyChecker` 分词后**精确匹配**（根，或根 + 第一个参数），并对规则做 1-2 token 格式校验 |
| 审批超时提示与真实等待不一致 | 真实等待硬编码 3 分钟，而配置与 UI 提示另有取值 | 单命令与命令链统一读 `approvalTimeoutMinutes`；超时/拒绝/取消/断连统一走 `resolve(id, result)` |

---

## 7. 运行与构建

### 7.1 构建环境

| 要求 | 版本 |
|---|---|
| JDK | 25（必须，`java.toolchain.languageVersion = 25`） |
| Gradle | 使用仓库内置 Wrapper |
| Fabric Loader | `loader_version` |
| Fabric API | `fabric_version` |
| Minecraft | `minecraft_version` |
| 映射 | Mojang Mappings |

### 7.2 构建命令

```powershell
# 完整构建（含 mod JAR、sources jar 与自动打包的语言资源包）
.\gradlew.bat build

# 汇总发布产物与 SHA256SUMS.txt 到 build/dist/
.\gradlew.bat assembleDist

# 归档本地 nightly 构建到 nightly-builds/<mc_version>/<mod_version>/
.\gradlew.bat archiveNightly

# 只编译
.\gradlew.bat compileJava

# 清理后构建
.\gradlew.bat clean build

# 运行 Minecraft 客户端（开发调试）
.\gradlew.bat runClient
```

构建产物：
- `build/libs/mcai-<minecraft_version>-<mod_version>.jar`（`META-INF/MANIFEST.MF` 自动写入 `Implementation-Version`、`Git-Commit`、`Git-Branch`、`Git-Dirty`）
- `build/libs/mcai-<minecraft_version>-<mod_version>-sources.jar`
- `build/libs/mcai-lang-pack-<minecraft_version>-<mod_version>.zip`（直接由 `mcai-lang-pack/pack.mcmeta` + `src/main/resources/assets/mcai/lang/` 单源打包）
- `build/dist/`（执行 `assembleDist` 后包含上述全部产物及 `SHA256SUMS.txt`）

`gradle.properties` 集中定义 Minecraft、Fabric Loader、Fabric API 和 Mod Menu 的版本。`minecraft_version` 用于解析游戏依赖和生成 JAR 名称；`processResources` 默认将 `fabric.mod.json` 的 `version` 展开为 `${mod_version}+mc${minecraft_version}`（可通过 `minecraft_dependency` 覆盖 `depends.minecraft` 范围）。`JavaCompile` 统一启用 UTF-8 编码、Java 25 release 与 `-Xlint:deprecation,unchecked,fallthrough`。

`mod_version` 遵循标准 SemVer 2.0.0（`X.Y.Z`、`X.Y.Z-alpha.N`、`X.Y.Z-beta.N`、`X.Y.Z-rc.N`），Gradle 在配置阶段自动校验格式。发布 Tag 统一采用 `v<mod_version>-mc<minecraft_version>`；推送 Tag 到 GitHub 后，`.github/workflows/release.yml` 会校验 Tag 与 `gradle.properties` 一致并自动跑 `./gradlew check assembleDist` 后发布 GitHub Release（预发布版本自动标记为 Pre-release）。CI（`.github/workflows/ci.yml`）覆盖 `main`、`mc-26.2` 与 `codex/mc-26.4` 三条分支。

### 7.3 依赖清单

| 依赖 | 版本 | scope | 说明 |
|---|---|---|---|
| Fabric Loader | `loader_version` | implementation | Fabric Mod 加载器 |
| Fabric API | `fabric_version` | implementation | 事件 API（聊天/生命周期/连接） |
| Mod Menu | 构建配置中的版本 | compileOnly | Mod 配置 GUI 入口，客户端可选 |
| Gson | (Maven Central latest) | transitive | JSON 解析（ToolDispatcher, ModConfig 等） |
| slf4j | (Fabric API 传递) | transitive | 日志 |
| Java HttpClient | JDK 25 内置 | - | OpenAIClient + WikiSearchProvider |

### 7.4 部署步骤

```bash
# 1. 按 gradle.properties 设置 minecraft_version 和 mod_version，再将 JAR 放入 mods/
cp "build/libs/mcai-${minecraft_version}-${mod_version}.jar" minecraft_server/mods/

# 2. 首次启动后配置文件自动生成
#    config/mcai/config.json       —— 主配置
#    config/mcai/system_prompt.txt —— 系统提示词（默认自动写入）
#    config/mcai/review_prompt.txt —— 审查提示词（默认自动写入）
#    config/mcai/personas/         —— 人格目录（内置自动提取）

# 3. 编辑 config.json 填入 API Key
#    "apiEndpoint": "https://api.deepseek.com",
#    "apiKey": "sk-xxx",
#    "model": "deepseek-v4-flash"

# 4. 启动服务器
java -Xmx4G -jar server.jar

# 6. 可选：服务器安装资源包强制翻译
#    客户端未装 Mod 时，使用 build/libs/ 或 build/dist/ 生成的 mcai-lang-pack-<mc>-<ver>.zip 作为服务器资源包
```

---

## 8. 配置与资源

### 8.1 运行时目录结构

```
config/mcai/
├── config.json                  # 主配置（GSON_SAVE 排除了提示词缓存字段）
├── system_prompt.txt            # 系统提示词（默认自动创建，可编辑）
├── review_prompt.txt            # 审查提示词（默认自动创建，可编辑）
├── scores.json                  # 玩家行为分持久化（运行时生成）
├── penalties.json               # 处罚历史持久化（运行时生成）
├── debug/
│   └── ai_debug_YYYY-MM-DD_HH-mm-ss.log  # AIDebugLogger 输出
└── personas/
    ├── tsundere.json            # 内置（首次启动自动提取）
    ├── pirate.json
    ├── chuuni.json
    ├── gentle.json
    ├── villager.json
    ├── piglin.json
    ├── ender_dragon.json
    └── creeper.json
```

### 8.2 配置字段速查

**AI 连接**

| 字段 | 默认 | 类型 | 说明 |
|---|---|---|---|
| `apiEndpoint` | `https://api.deepseek.com` | URL | AI API 端点 |
| `apiKey` | 空 | String | API Key（HTTP 模式会警告） |
| `model` | `deepseek-v4-flash` | String | 模型名 |
| `compatibilityMode` | false | boolean | 兼容模式（只传 model，适配 LM Studio） |

**AI 参数**

| 字段 | 默认 | 范围 | 说明 |
|---|---|---|---|
| `triggerPrefix` | `!ai` | - | 聊天触发前缀 |
| `maxTokens` | 2048 | 256–8192 | AI 最大输出 token |
| `temperature` | 0.75 | 0.0–2.0 | 随机性 |
| `thinkingLevel` | 1 | 0–3 | 思考深度（0=关闭） |
| `contextMaxChars` | 20000 | 2000–100000 | 历史对话最大字符 |
| `maxToolCalls` | 15 | 1–50 | 单次对话最大工具轮数 |

**命令审批**

| 字段 | 默认 | 说明 |
|---|---|---|
| `strictMode` | true | 严格模式（非 safeCommands 的命令全部需要审批） |
| `requireApprovalCommands` | op, deop, ban, ban-ip... | 必须审批的命令根列表 |
| `safeCommands` | help, list, seed, locate, version, data get | 免审批只读命令（规则必须是 1-2 个 token） |
| `aiCooldownSeconds` | 60 | 非管理员冷却（秒） |
| `aiMaxConcurrent` | 3 | 非管理员最大并发数（0 = 不限制） |
| `apiConnectTimeoutSeconds` | 10 | API 连接超时（秒） |
| `apiRequestTimeoutSeconds` | 60 | API 单次请求超时（秒） |
| `apiLoopTimeoutSeconds` | 300 | Tool-call 循环总超时（秒） |
| `commandExecTimeoutSeconds` | 30 | 单条命令执行超时（秒） |
| `maxChainCommands` | 10 | 命令链最大条数 |

**审查系统**

| 字段 | 默认 | 说明 |
|---|---|---|
| `enableAutoReview` | true | 自动审查开关 |
| `reviewIntervalMinutes` | 30 | 审查周期 |
| `yellowCardThreshold` | -30 | 黄牌分数阈值（警告） |
| `redCardThreshold` | -60 | 红牌分数阈值（踢出审批） |
| `scoreRecoveryPerInterval` | 5 | 每周期恢复量（cap at 0） |
| `approvalTimeoutMinutes` | 10 | 命令 / 命令链 / 红牌踢出**共用**的审批超时；命令超时取消，红牌超时自动批准 |
| `reviewApiEndpoint` / `reviewApiKey` / `reviewModel` | 空 | 独立审查模型配置（空=跟随聊天系统） |

**知识库 / 人格 / 提示词**

| 字段 | 默认 | 说明 |
|---|---|---|
| `wikiLanguage` | `zh_cn` | Wiki 搜索语言（zh_cn / en_us） |
| `activePersona` | `default` | 当前激活的人格 |
| `personaLanguage` | 空 | 人格语言（空=跟随客户端游戏语言） |
| `promptLanguage` | `zh_cn` | 内置提示词语言 |
| `systemPromptPath` / `reviewPromptPath` | 空 | 自定义提示词文件路径 |

### 8.3 内置人格文件格式

```json
{
  "id": "villager",
  "name": "村民",
  "summary": "Minecraft 经典 NPC",
  "content": "你是一个 Minecraft 村民...",
  "translations": {
    "en_us": {
      "name": "Villager",
      "summary": "Classic Minecraft NPC",
      "content": "You are a Minecraft villager..."
    }
  }
}
```

必填字段：`id`, `name`, `content`。可选：`summary`, `translations`。`id` 禁止包含 `/` `\` `..`。

### 8.4 i18n 语言文件

位置：`src/main/resources/assets/mcai/lang/{zh_cn,en_us}.json`

所有用户可见字符串通过 `Component.translatable("mcai.xxx")` 引用，禁止硬编码文本。

服务器端资源包：`mcai-lang-pack/` — 仅保留 `pack.mcmeta`（使用 `min_format` / `max_format` 声明格式 75–104），语言 JSON 直接从 `src/main/resources/assets/mcai/lang/` 单源引用，由 `./gradlew langPackZip` 自动打包为 `mcai-lang-pack-<mc>-<ver>.zip`。

---

## 9. v1.7.2-alpha.1 安全与可靠性加固

> 1.7.2 是在 `1.7.1` 正式版之上的一次 P0/P1 加固，属于**本地开发构建（未发布）**。
> 主题：收紧命令白名单语义、统一审批超时与清理、隔离跨世界 AI 回调、提升搜索路由可靠性。

### 9.1 严格模式白名单收紧（P0）

| 项 | 1.7.1 | 1.7.2 |
|---|---|---|
| 默认白名单 | `locate, seed, list, help, say, title, tell, msg, w, fetchprofile, scoreboard, version, data get` | `help, list, seed, locate, version, data get` |
| 匹配方式 | 字符串前缀 `command.toLowerCase().startsWith(safe)` | 分词后精确匹配：单 token 规则匹配根；双 token 规则匹配「根 + 第一个参数」 |
| 规则校验 | 无 | 1-2 个 token，每个匹配 `[a-z0-9_-]+`；非法规则丢弃并告警；全部非法则回退默认 |
| 空命令 | 可能进入执行流程 | 一律需要审批，`executeCommand` 立即返回 `§c命令不能为空` |

- 移除 `say` / `title` / `tell` / `msg` / `w` / `fetchprofile` / `scoreboard`：它们会发送消息、展示标题或修改计分板，属于有副作用的操作，必须走审批。
- `data get` 是显式的二级规则，只放行 `data get ...`；其他 `data` 子命令（如 `data merge`）仍需审批。
- 修复旧实现的前缀绕过：`data get` 规则过去也会放行 `data getevil`。
- 管理员仍可通过 `safeCommands` 扩展白名单，但每条规则都要经过格式校验。
- 同步补齐 Mod 内部命令禁用列表：新增 `aikb` / `aikill` / `aicontrol` / `aidebug` / `aipersona` / `airesetprompts` / `aireview` / `aiscore`，
  使其覆盖 `CommandRegistry` / `ReviewCommandRegistry` 注册的全部命令根（详见附录 C.1）。

### 9.2 审批超时统一与唯一清理入口（P0）

- 单命令与命令链**都**读取 `ModConfig.getApprovalTimeoutMinutes()`（默认 10 分钟，范围 1-60），取代硬编码的 `future.get(3, TimeUnit.MINUTES)`；包内静态 `CommandExecutionService.approvalTimeoutMinutes(ModConfig)` 是唯一取值来源。
- `CommandApprovalManager.resolve(long id, String result)` 是唯一清理入口：移除 ID、移除玩家索引、完成 future；命令链若在执行则中断执行线程。超时 / 拒绝 / 取消 / 断连四条竞态路径全部走它，避免状态残留，也保证「只有一个赢家」。
- i18n：`mcai.cmd.exec.timeout` 与新增的 `mcai.cmd.chain.timeout` 均接收 `%s` 分钟数；`mcai.cmd.hover.timeout` 为 ` §7(%s分钟超时)` / ` §7(%smin timeout)`，界面提示与真实等待一致。
- 附带效果：命令审批的默认等待时间由 3 分钟变为 **10 分钟**（与红牌审批同一配置项）。

### 9.3 AI 回调生命周期隔离（P1）

- 新增 `AiLifecycleGate`（`AtomicLong generation`）：`current()` / `capture()` / `advance()` / `isCurrent(long)` / `runIfCurrent(long, Runnable)`。
- `MCAIMod` 持有 `final AiLifecycleGate lifecycleGate`，在 `SERVER_STARTED` 与 `SERVER_STOPPING` 中 `advance()`，并同时调用 `chatHandler.cancelInFlightRequests()`。
- `ChatHandler` 新增 `inFlightRequests`（`ConcurrentMap<Long, Future<?>>`）与 `requestSeq`；`cancelInFlightRequests()` 取消所有未完成请求（`killAIThreads()` 也会调用），`getInFlightRequestCount()` 供测试与诊断。
- 每个 AI 请求在提交时 `capture()`，在写回聊天日志 / 对话历史 / 玩家消息前，于 worker 线程和 `server.execute(...)` 回调内**各校验一次** `isCurrent(...)`；失败则整段丢弃。`handleConsoleAIQuery` 使用同一守卫。
- 效果：退出世界、切换世界或重启服务器后，旧请求的回复不会污染新世界。

### 9.4 搜索路由可靠性（P1）

`SearchRouter` 重写：`ThreadPoolExecutor(core=0, max=16, 60s, SynchronousQueue, AbortPolicy)` + 公平 `Semaphore(4)`；超时 `future.cancel(true)` 中断在途任务；并发上限/线程池饱和转成可识别的失败结果（搜索返回 `SearchResult.error(...)`，读取返回 `Wiki 读取超时: <title>` / `Wiki 读取失败: <title>`），而不是静默空结果或悬挂；`InterruptedException` 取消任务并**重新置位调用线程的中断标志**。新增 4 参测试构造 `(SearchProvider, long, int, int)`。

### 9.5 配置与测试

- `ModConfig`：静态 `CONFIG_PATH` 字段改为延迟 `configPath()` 方法；新增 `public static ModConfig load(Path)` 重载；新增 `DEFAULT_REQUIRE_APPROVAL_COMMANDS`；`aiMaxConcurrent` 语义改为 `< 0 → 0`、`> 1000 → 1000`（**0 = 不限制**）。
- 客户端 GUI 新增 `mcai.config.max_concurrent` 字段与 `mcai.config.tip.max_concurrent` 提示，并新增数字输入 + tooltip 辅助方法 `nt(...)`。
- 新增 5 个测试类（共 77 个 `@Test`）：

| 测试类 | `@Test` 数 | 覆盖 |
|---|---|---|
| `CommandSafetyCheckerTest` | 26 | 白名单精确匹配、前缀绕过、`data get` 二级规则、副作用命令需审批、规则校验、禁用命令 |
| `CommandApprovalManagerTest` | 20 | ID 全局唯一/不复用、`resolve` 清理与幂等、超时 vs 拒绝竞态、断连 vs 取消竞态、命令链中断、查询排序 |
| `ModConfigApprovalTest` | 19 | `aiMaxConcurrent=0` 语义、审批超时取值、白名单默认值与格式校验（走 `load(Path)`） |
| `SearchRouterTimeoutTest` | 6 | 连续超时不耗尽线程、调用方中断保留、并发上限/饱和返回可识别失败 |
| `ChatLifecycleIsolationTest` | 6 | 世界切换后旧回复不写入聊天日志/历史/玩家消息、新世界请求正常、控制台同样受保护 |

- 全量统计：**208 个 `@Test`，16 个测试类**（`src/test/`，JUnit 5；新增测试不依赖 Mockito）。

---

## 附录 A：AI 工具定义清单

AI 通过 `buildToolDefinitions()` 注册 10 个工具：

| # | 工具名 | 参数 | 说明 | 触发条件 |
|---|---|---|---|---|
| 1 | `search_knowledge_base` | `query: string` | 搜索 Minecraft Wiki（中文/英文站） | 玩家询问游戏知识时 |
| 2 | `execute_minecraft_command` | `command: string` | 执行单条 MC 命令（危险命令走审批） | 需要执行游戏操作时 |
| 3 | `execute_command_chain` | `commands: string[]`, `interval: int` | 多条命令打包为一个审批单元，支持 0–10 秒间隔 | 多步骤任务（给物品+传送+附魔） |
| 4 | `get_server_status` | 无 | 时间/天气/生物群系/TPS | 玩家询问服务器状态 |
| 5 | `get_game_rules` | 无 | 18 项游戏规则状态 | 玩家询问规则 |
| 6 | `get_debug_info` | 无 | F3 调试信息（光照/区块/注视目标） | 需要精确环境数据 |
| 7 | `get_installed_mods` | 无 | 已安装 Mod 列表+版本 | 识别 Mod 物品命名空间 |
| 8 | `get_player_effects` | 无 | 药水效果 | 玩家询问自己的 buff/debuff |
| 9 | `get_player_advancements` | 无 | 进度完成情况 | 玩家询问进度 |
| 10 | `get_player_inventory` | 无 | 物品栏详情 | 玩家询问物品 |

**循环终止条件**：`maxToolCalls` 轮用完后，自动追加 user 收敛消息，最终调用不带 tools 的 API 获取收敛回复。

---

## 附录 B：审批超时与取消对照表

| 审批类型 | 超时 | 超时行为 | 取消方式 |
|---|---|---|---|
| 命令审批（execute_minecraft_command） | `approvalTimeoutMinutes`（默认 10 分钟，范围 1-60） | **取消**（`resolve()` 清理后返回 `mcai.cmd.exec.timeout`） | `/aicancel <id>` 或断开连接 |
| 命令链审批（execute_command_chain） | 同上（命令与命令链共用同一取值） | **取消**（`resolve()` 清理并中断执行中命令链，返回 `mcai.cmd.chain.timeout`） | `/aicancel <id>` 或断开连接 |
| 红牌踢出（AdminApprovalQueue） | 同上 `approvalTimeoutMinutes` | **自动批准执行** | `/aireview reject <id>` |

**关键区别**：AI 工具调用的审批超时是「温和取消」（不再执行），而行为审查的红牌审批超时是「自动批准」（默认管理员不在时也执行踢出）。

**1.7.2 变化**：命令 / 命令链审批不再硬编码 3 分钟，改为读取 `approvalTimeoutMinutes`（与红牌审批同一配置项），默认等待因此由 3 分钟变为 **10 分钟**；界面超时提示与真实等待由同一取值驱动。

---

## 附录 C：命令安全矩阵

### C.1 FORBIDDEN_ROOTS（AI 禁止调用，`CommandSafetyChecker.FORBIDDEN_ROOTS`）

```
ai, aikb, aiwiki, aiquery, aiaccept, aireject, aicancel, aireload, airesetprompts,
aitest, aicheck, aiscore, aikill, aicontrol, aidebug, aipersona, aireview
```

> 该列表必须覆盖 `CommandRegistry` / `ReviewCommandRegistry` 注册的**全部** Mod 命令根。
> v1.7.2 补齐了原先遗漏的 `aikb` / `aikill` / `aicontrol` / `aidebug` / `aipersona` /
> `airesetprompts` / `aireview` / `aiscore` —— 遗漏时 AI 可通过 `execute_minecraft_command`
> 直接触发 `/aikill`、`/aireload`、`/airesetprompts` 等危险运维命令。
> `aiwiki` / `aicheck` 为历史遗留名称，保留以防旧配置或别名声效。

### C.2 requireApprovalCommands（必须审批）

```
op, deop, ban, ban-ip, pardon, pardon-ip, kick, kill, damage, execute, stop, whitelist, save-all, reload
```

### C.3 safeCommands（严格模式下免审批）

```
help, list, seed, locate, version, data get
```

与 `ModConfig.DEFAULT_SAFE_COMMANDS` / `CommandSafetyChecker.DEFAULT_SAFE_COMMANDS` 一致。已移除 `say` / `title` / `tell` / `msg` / `w` / `fetchprofile` / `scoreboard` —— 它们会发送消息、展示标题或修改计分板，属于有副作用的操作，必须走审批。`data get` 是显式的二级规则，只放行 `data get ...`，其他 `data` 子命令（如 `data merge`）仍需审批。

### C.4 严格模式判断逻辑（分词精确匹配）

```
needsApproval(command):
  0. tokens 为空（空 / 纯空白命令） → true
  1. root ∈ requireApprovalCommands → true          // 审批名单优先于白名单
  2. strictMode = false → false
  3. root ∈ safeRoots（单 token 规则） → false
  4. tokens.size() >= 2 且 tokens[1] ∈ safeSubCommands[root]（双 token 规则） → false
  5. 否则 → true
```

**与旧实现的差异**：旧实现用 `command.toLowerCase().startsWith(safe)` 做前缀匹配，导致 `data get` 规则同时放行 `data getevil`。现改为分词后的精确匹配：单 token 规则只匹配命令根，双 token 规则匹配「根 + 第一个参数」；规则本身还必须是 1-2 个 token（`[a-z0-9_-]+`），否则会在 `CommandSafetyChecker.parseSafeCommands()` 与 `ModConfig.sanitizeSafeCommands()` 中被丢弃并告警。

---

## 附录 D：线程安全与并发模型

### D.1 并发集合使用

| 数据结构 | 类型 | 用途 |
|---|---|---|
| `pendingById` | `ConcurrentMap<Long, PendingCommand>` | 待审批单命令索引（`CommandApprovalManager`） |
| `pendingChains` | `ConcurrentMap<Long, PendingChain>` | 待审批命令链索引（`CommandApprovalManager`） |
| `pendingByPlayer` | `ConcurrentMap<UUID, Set<Long>>` | 玩家 → 待审批 ID 集合（`CommandApprovalManager`） |
| `idGenerator` | `AtomicLong` | 全局唯一递增 ID（`CommandApprovalManager`，从 1 开始，永不复用） |
| `inFlightRequests` | `ConcurrentMap<Long, Future<?>>` | 在途 AI 请求（ChatHandler），停服 / 切世界时取消 |
| `history` | `ConcurrentHashMap<UUID, List<ChatMessage>>` | 每玩家对话历史，value 为 `Collections.synchronizedList(new LinkedList<>())` |
| `lastAICallTime` | `ConcurrentMap<UUID, Long>` | 非管理员冷却时间戳 |
| `scores` / `lastRecoveryTime` | `ConcurrentHashMap<UUID, Integer/Long>` | 行为分数持久化 |
| `items` / `timeouts` | `ConcurrentMap<Integer, ApprovalItem/ScheduledFuture>` | 红牌审批队列 |

### D.2 volatile 关键字使用

| 字段 | 类 | 说明 |
|---|---|---|
| `toolDispatcher` | ChatHandler | 退出/重载后引用需更新 |
| `aiExecutor` | ChatHandler | killAIThreads 后重建 |
| `chatEnabled` | ChatHandler | 运行时开关 |
| `searchRouter` | MCAIMod | reloadConfig 重建 |
| `chatReviewSystem` | MCAIMod | SERVER_STARTED 创建（仅专用服务器） |
| `config` | MCAIMod | reloadConfig 更新 |
| `aiClient` / `reviewClient` | MCAIMod | reloadConfig 重建 |
| `chatLog.cachedPeek` / `chatLog.dirty` | ChatLog | 脏标记缓存 |
| `PendingChain.executing` / `executionThread` | CommandExecutionService.PendingChain | 执行状态标记（由 `CommandApprovalManager.interruptChain` 读取） |
| `AiLifecycleGate.generation` | AiLifecycleGate | `AtomicLong`（非 volatile）：`advance()` 递增，`isCurrent()` 读取 |
| `ApprovalItem.resolved` | AdminApprovalQueue | synchronized(item) 保护 |

### D.3 synchronized 块保护

| 对象 | 保护范围 |
|---|---|
| `ChatLog.log` | add(), peek(), clear() |
| `playerHistory (LinkedList)` | ChatHandler.handleAIQuery 中的 trimHistory |
| `AdminApprovalQueue.ApprovalItem` | tryResolve — 每条目只 resolve 一次 |
| `PenaltyHistory.recentPenalties` | addEvent(), purgeOld(), save() |

> `CommandApprovalManager` 的 pending 映射不额外加锁：`ConcurrentHashMap.remove` 的原子性是「同一 ID 只能被清理一次」的裁决者，`completeQuietly` 再做幂等完成。

---

## 附录 E：数据文件清单

### E.1 运行时生成的持久化文件

| 文件 | 路径 | 读写时机 | 格式 |
|---|---|---|---|
| `config.json` | `config/mcai/` | 启动加载 + `/aireload` + 配置监视器 | JSON（GSON_SAVE 排除提示词字段） |
| `system_prompt.txt` | `config/mcai/` | 首次访问自动创建 + `/airesetprompts` 重置 | 纯文本 |
| `review_prompt.txt` | `config/mcai/` | 首次访问自动创建 + `/airesetprompts` 重置 | 纯文本 |
| `scores.json` | `config/mcai/` | addScore/tryRecover/resetScore 每次变更 + SERVER_STOPPING | JSON（UUID → score + lastRecoveryTime） |
| `penalties.json` | `config/mcai/` | 每次审查后 save() | JSON（cycle + events[]） |
| `ai_debug_*.log` | `config/mcai/debug/` | `/aidebug start` 创建 + stop 关闭 | 纯文本 |
| `review_last_response.txt` | `config/mcai/` | 每次审查后 | 纯文本（>100KB 自动分片） |
| `review_last_reasoning.txt` | `config/mcai/` | 每次审查后 | 纯文本（>100KB 自动分片） |

### E.2 不打入 JAR 的外部资源

| 路径 | 说明 | 部署方式 |
|---|---|---|
| `mcai-lang-pack/pack.mcmeta` | 服务器强制资源包清单（配合单源 `lang/` 自动打包为 `mcai-lang-pack-*.zip`） | 设为 `server.properties` 的 `resource-pack` |

---

## 附录 F：i18n 键命名约定

所有 `Component.translatable()` 使用以下命名空间模式：

```
mcai.{模块}.{功能}[.{子功能}]
```

| 前缀 | 对应模块 | 示例 |
|---|---|---|
| `mcai.chat.` | ChatHandler | `mcai.chat.thinking_anim`, `mcai.chat.cooldown` |
| `mcai.cmd.` | CommandRegistry | `mcai.cmd.ai.broadcast`, `mcai.cmd.accept.invalid` |
| `mcai.cmd.exec.` | CommandExecutionService | `mcai.cmd.exec.broadcast_direct`, `mcai.cmd.exec.cancel_hint` |
| `mcai.cmd.review.` | ReviewCommandRegistry | `mcai.review.started`, `mcai.review.approve.done` |
| `mcai.cmd.persona.` | PersonaManager / aipersona | `mcai.cmd.persona.list_header`, `mcai.cmd.persona.set_done` |
| `mcai.review.` | ChatReviewSystem / ReviewEngine | `mcai.review.status.empty`, `mcai.review.kick_broadcast` |
| `mcai.cmd.chain.` | CommandExecutionService / CommandChainExecutor | `mcai.cmd.chain.timeout`（`%s` 分钟）, `mcai.cmd.chain.request` |
| `mcai.config.` | MCAIConfigScreen | `mcai.config.max_concurrent`, `mcai.config.tip.max_concurrent` |
| `mcai.persona.` | 内置人格 | `mcai.persona.default.name`（DEFAULT_PERSONA 的 i18n key） |

> 审批相关文案统一使用 `%s` 占位：`mcai.cmd.exec.timeout`（分钟 + 命令）、`mcai.cmd.chain.timeout`（分钟）、`mcai.cmd.hover.timeout`（分钟）。

---

## 附录 G：Mojang API Gotchas 速查

| 项目 | Mojang (26.2+) | 说明 |
|---|---|---|
| 包名 | `CommandSourceStack` | 不是 ServerCommandSource |
| 命令源构造 | `server.createCommandSourceStack()` + 链式 `with*` | 26.3 起构造函数移除 textName/displayName，改用 `withSource()/withPermission()/withPosition()/withRotation()/withLevel()` |
| 命令执行 | `parseBox().parse()` + `Commands.performCommand()` | 新版命令 API 不公开 `Commands.getDispatcher()` |
| 命令参数 | `StringArgument` / `IntegerArgument` / `LongArgument` | 26.4 的建议命令树会拒绝原始 Brigadier 参数类型 |
| 权限与补全 | `PermissionProviderCheck` / `SuggestionProviders.serverOnly()` | 26.4 的建议命令树会拒绝普通谓词和建议回调 |
| 命令注册 | `Commands.literal()` | 不是 `CommandManager.literal()` |
| 纯文本组件 | `Component.literal()` | 不是 `Text.literal()` |
| 玩家 | `ServerPlayer` | 不是 ServerPlayerEntity |
| 世界访问 | `player.level()` | 不是 player.getEntityWorld() |
| 权限 | `LevelBasedPermissionSet.OWNER` | 不是 LeveledPermissionPredicate.OWNERS |
| KeyEvent | 新增 | MC 26.3 Snapshot 4 从 GLFW 切到 SDL3 |
| 屏幕 | `Minecraft.setScreenAndShow()` | `setScreen()` 已移除 |
| 屏幕覆盖 | `canInterruptWithAnotherScreen() → true` | 必须返回 true 才能被其他屏幕覆盖 |
| 屏幕截取 | `Screenshot.captureScreenshot(File)` | 需要 File 参数 |

---

> **维护者**: MCAI 项目团队
> **当前构建版本**：见 `gradle.properties` 中的 `mod_version` 和 `minecraft_version`。
