package com.example.mcai.handler;

import com.example.mcai.MCAIMod;
import com.example.mcai.config.ModConfig;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ParseContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.permissions.LevelBasedPermissionSet;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Minecraft 命令执行门面（facade）。
 *
 * <p>本类保留原有对外 API，内部委托给四个单一职责的协作者：
 * <ul>
 *   <li>{@link CommandSafetyChecker} —— 归一化、禁用列表、严格模式白名单与审批判定</li>
 *   <li>{@link CommandApprovalManager} —— 全局 ID、pending 映射、超时清理、断连/取消</li>
 *   <li>{@link CommandChainExecutor} —— 单命令与命令链的调度、执行上下文与结果汇总</li>
 *   <li>{@link ApprovalNotifier} —— 管理员广播与可点击的批准/拒绝/取消组件</li>
 * </ul>
 */
public class CommandExecutionService {
    private static final String EXECUTION_FAILED_PREFIX = "Execution failed: ";

    private final MCAIMod mod;
    private final CommandApprovalManager approvals = new CommandApprovalManager();
    private final CommandChainExecutor chainExecutor;
    private final ApprovalNotifier notifier;

    public CommandExecutionService(MCAIMod mod) {
        this.mod = mod;
        this.notifier = new ApprovalNotifier(mod);
        this.chainExecutor = new CommandChainExecutor(mod, this::executeWithContext);
    }

    /**
     * 等待管理员审批的命令项。id 全局唯一，不会因为删除/审批而漂移。
     */
    public static class PendingCommand {
        public final long id;
        public final UUID requesterId;
        public final String requesterName;
        public final String command;
        public final long createdAt;
        public final CompletableFuture<String> future = new CompletableFuture<>();
        /** 请求者上下文（审批执行时使用，而非管理员上下文） */
        public final net.minecraft.server.level.ServerLevel requesterLevel;
        public final net.minecraft.core.BlockPos requesterPos;
        public final net.minecraft.world.phys.Vec2 requesterRot;

        public PendingCommand(long id, UUID requesterId, String requesterName, String command,
                              net.minecraft.server.level.ServerLevel level,
                              net.minecraft.core.BlockPos pos, net.minecraft.world.phys.Vec2 rot) {
            this.id = id;
            this.requesterId = requesterId;
            this.requesterName = requesterName;
            this.command = command;
            this.createdAt = System.currentTimeMillis();
            this.requesterLevel = level;
            this.requesterPos = pos;
            this.requesterRot = rot;
        }
    }

    /**
     * 等待管理员审批的命令链。多条命令作为一个审批单元。
     */
    public static class PendingChain {
        public final long id;
        public final UUID requesterId;
        public final String requesterName;
        public final List<String> commands;
        public final int intervalSeconds;
        public final long createdAt;
        public final CompletableFuture<String> future = new CompletableFuture<>();
        public volatile boolean executing = false;
        public volatile Thread executionThread = null;

        public PendingChain(long id, UUID requesterId, String requesterName,
                            List<String> commands, int intervalSeconds) {
            this.id = id;
            this.requesterId = requesterId;
            this.requesterName = requesterName;
            this.commands = List.copyOf(commands);
            this.intervalSeconds = intervalSeconds;
            this.createdAt = System.currentTimeMillis();
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // 安全判定（委托 CommandSafetyChecker）
    // ═══════════════════════════════════════════════════════════════

    /** 基于当前配置构建安全判定器（配置热重载后立即生效）。 */
    private CommandSafetyChecker safetyChecker() {
        ModConfig config = mod.getConfig();
        return new CommandSafetyChecker(config.isStrictMode(),
                config.getRequireApprovalCommands(), config.getSafeCommands());
    }

    /** 是否需要管理员审批。 */
    public boolean needsApproval(String command) {
        return safetyChecker().needsApproval(command);
    }

    /** 移除命令字符串开头的 /，兼容 AI 多带斜杠的情况 */
    public static String normalizeCommand(String command) {
        return CommandSafetyChecker.normalize(command);
    }

    /**
     * 命令与命令链共用的审批超时（分钟）。
     * 单命令与命令链两条路径都只调用此方法，保证审批超时语义完全一致。
     */
    public static int approvalTimeoutMinutes(ModConfig config) {
        return config.getApprovalTimeoutMinutes();
    }

    /** 审批超时分钟数（命令与命令链共用同一配置）。 */
    private int approvalTimeoutMinutes() {
        return approvalTimeoutMinutes(mod.getConfig());
    }

    // ═══════════════════════════════════════════════════════════════
    // 单条命令
    // ═══════════════════════════════════════════════════════════════

    public String executeCommand(String command, ServerPlayer player) {
        MinecraftServer server = mod.getServer();
        if (server == null) return "server not ready";

        final String normalizedCommand = normalizeCommand(command);
        if (normalizedCommand.isEmpty()) {
            return "§c命令不能为空";
        }
        if (safetyChecker().isForbidden(normalizedCommand)) {
            return "forbidden: mod internal command";
        }

        if (player != null && needsApproval(normalizedCommand)) {
            PendingCommand pending = approvals.registerCommand(
                    player.getUUID(), player.getScoreboardName(), normalizedCommand,
                    (net.minecraft.server.level.ServerLevel) player.level(),
                    player.blockPosition(), player.getRotationVector());

            final int timeoutMinutes = approvalTimeoutMinutes();
            notifier.notifyPendingCommand(pending, server, timeoutMinutes);

            try {
                String result = pending.future.get(timeoutMinutes, TimeUnit.MINUTES);
                return result != null ? result : "§7Command executed";
            } catch (java.util.concurrent.TimeoutException e) {
                // 统一清理：移除 ID、玩家索引与 future
                approvals.resolve(pending.id, timeoutResult(timeoutMinutes, normalizedCommand));
                return timeoutResult(timeoutMinutes, normalizedCommand);
            } catch (Exception e) {
                approvals.resolve(pending.id, "§7[Approval error] " + e.getMessage());
                return "§7[Approval error] " + e.getMessage();
            }
        }

        String playerName = player != null ? player.getScoreboardName() : "console";
        return chainExecutor.runOnServerThread(normalizedCommand, player, playerName, server);
    }

    /** 单命令执行超时文案（含配置的分钟数）。 */
    private String timeoutResult(int timeoutMinutes, String command) {
        return Component.translatable("mcai.cmd.exec.timeout",
                String.valueOf(timeoutMinutes), command).getString();
    }

    // ═══════════════════════════════════════════════════════════════
    // 命令执行（服务端线程上的真实执行）
    // ═══════════════════════════════════════════════════════════════

    public String executeAsOp(String command, MinecraftServer server) {
        return executeAsOp(command, server, null, null, null);
    }

    public String executeAsOp(String command, MinecraftServer server, ServerPlayer player) {
        return executeAsOp(command, server, (net.minecraft.server.level.ServerLevel) player.level(),
                player.blockPosition(), player.getRotationVector());
    }

    /** 供 {@link CommandChainExecutor} 回调：按上下文决定用请求者还是控制台身份执行。 */
    private String executeWithContext(String command, MinecraftServer server, ServerPlayer contextPlayer) {
        return contextPlayer != null ? executeAsOp(command, server, contextPlayer) : executeAsOp(command, server);
    }

    private String executeAsOp(String command, MinecraftServer server, net.minecraft.server.level.ServerLevel level,
                               net.minecraft.core.BlockPos pos, net.minecraft.world.phys.Vec2 rot) {
        command = normalizeCommand(command);
        try {
            StringBuilder out = new StringBuilder();
            AtomicBoolean executionFailed = new AtomicBoolean();
            // 26.3-pre-1: CommandSourceStack 构造函数签名变化（不再接受 textName/displayName），
            // 改用 createCommandSourceStack() + 链式 with* 方法
            var src = server.createCommandSourceStack()
                    .withSource(new CommandSource() {
                        public void sendSystemMessage(Component msg) { out.append(msg.getString()).append("\n"); }
                        public boolean acceptsSuccess() { return true; }
                        public boolean acceptsFailure() { return true; }
                        public boolean alwaysAccepts() { return false; }
                        public boolean shouldInformAdmins() { return false; }
                    })
                    .withPermission(LevelBasedPermissionSet.OWNER)
                    .withCallback((success, value) -> {
                        if (!success) executionFailed.set(true);
                    });
            if (pos != null) {
                src = src.withPosition(net.minecraft.world.phys.Vec3.atCenterOf(pos));
            }
            if (rot != null) {
                src = src.withRotation(rot);
            }
            if (level != null) {
                src = src.withLevel(level);
            }
            var parsed = server.getCommands().parseBox().parse(command, ParseContext.of(src));
            parsed.unpack();
            Commands.performCommand(src, parsed, command);
            String result = out.toString().trim();
            if (executionFailed.get()) return (EXECUTION_FAILED_PREFIX + result).stripTrailing();
            return result.isEmpty() ? "Command executed" : result;
        } catch (CommandSyntaxException e) {
            return "Syntax error: " + e.getMessage();
        } catch (Exception e) {
            return EXECUTION_FAILED_PREFIX + e.getMessage();
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // 审批：批准 / 拒绝
    // ═══════════════════════════════════════════════════════════════

    public int approveCommand(ServerPlayer admin, long id) {
        PendingCommand pending = approvals.removeCommand(id);
        if (pending == null) {
            return 0;
        }
        MinecraftServer server = mod.getServer();
        String result = "Command executed";
        if (server != null) {
            // 使用请求者的上下文执行命令，而非管理员上下文
            result = executeAsOp(pending.command, server, pending.requesterLevel,
                    pending.requesterPos, pending.requesterRot);
        }
        admin.sendSystemMessage(Component.translatable("mcai.cmd.exec.approved", String.valueOf(id), pending.command));
        CommandApprovalManager.completeQuietly(pending.future, result);
        return 1;
    }

    public int rejectCommand(ServerPlayer admin, long id) {
        PendingCommand pending = approvals.removeCommand(id);
        if (pending == null) {
            return 0;
        }
        admin.sendSystemMessage(Component.translatable("mcai.cmd.exec.rejected", String.valueOf(id), pending.command));
        CommandApprovalManager.completeQuietly(pending.future,
                "[Approval rejected] Admin rejected: /" + pending.command);
        return 1;
    }

    // ═══════════════════════════════════════════════════════════════
    // 查询待审批项
    // ═══════════════════════════════════════════════════════════════

    public List<PendingCommand> getPendingCommands(UUID playerId) { return approvals.commandsOf(playerId); }

    public List<PendingCommand> getAllPendingCommands() { return approvals.allCommands(); }

    public PendingChain getPendingChain(long id) { return approvals.getChain(id); }

    public List<PendingChain> getAllPendingChains() { return approvals.allChains(); }

    public List<PendingChain> getPlayerPendingChains(UUID playerId) { return approvals.chainsOf(playerId); }

    /** 玩家断线：取消其全部待审批命令与命令链。 */
    public void cleanupPlayer(UUID playerId) {
        approvals.cleanupPlayer(playerId);
    }

    // ═══════════════════════════════════════════════════════════════
    // 命令链
    // ═══════════════════════════════════════════════════════════════

    /**
     * 提交命令链等待审批。如果链中任一命令需要审批，整链进入审批流程；否则直接执行。
     */
    public String submitChain(List<String> commands, int intervalSeconds, ServerPlayer player) {
        MinecraftServer server = mod.getServer();
        if (server == null) return "server not ready";

        if (commands == null || commands.isEmpty()) {
            return "§c命令链不能为空";
        }
        int maxChain = mod.getConfig().getMaxChainCommands();
        if (commands.size() > maxChain) {
            return "§c命令链最多 " + maxChain + " 条命令";
        }
        if (intervalSeconds < 0 || intervalSeconds > CommandChainExecutor.MAX_CHAIN_INTERVAL) {
            return "§c命令间隔必须在 0-" + CommandChainExecutor.MAX_CHAIN_INTERVAL + " 秒之间";
        }

        List<String> normalized = new ArrayList<>(commands.size());
        for (String cmd : commands) {
            normalized.add(normalizeCommand(cmd));
        }

        // 禁用命令与空命令校验
        CommandSafetyChecker checker = safetyChecker();
        for (String cmd : normalized) {
            if (cmd.isEmpty()) {
                return "§c命令链包含空命令";
            }
            if (checker.isForbidden(cmd)) {
                return "§c命令链包含禁止的命令: " + CommandSafetyChecker.rootOf(cmd);
            }
        }

        // 只要链中任一命令需要审批，整链作为一个审批单元
        boolean needsApproval = player != null && normalized.stream().anyMatch(checker::needsApproval);
        if (!needsApproval) {
            return chainExecutor.executeDirect(normalized, intervalSeconds, player, server);
        }

        PendingChain chain = approvals.registerChain(
                player.getUUID(), player.getScoreboardName(), normalized, intervalSeconds);

        final int timeoutMinutes = approvalTimeoutMinutes();
        notifier.notifyPendingChain(chain, server, timeoutMinutes);

        try {
            String result = chain.future.get(timeoutMinutes, TimeUnit.MINUTES);
            return result != null ? result : "§7命令链已执行";
        } catch (java.util.concurrent.TimeoutException e) {
            // 统一清理：移除 ID、玩家索引与 future，并中断可能已开始的执行
            String msg = Component.translatable("mcai.cmd.chain.timeout",
                    String.valueOf(timeoutMinutes)).getString();
            approvals.resolve(chain.id, msg);
            return msg;
        } catch (Exception e) {
            approvals.resolve(chain.id, "§7[审批异常] " + e.getMessage());
            return "§7[审批异常] " + e.getMessage();
        }
    }

    /**
     * 管理员批准命令链。
     */
    public int approveChain(ServerPlayer admin, long id) {
        PendingChain chain = approvals.startChainExecution(id);
        if (chain == null) {
            return 0;
        }

        MinecraftServer server = mod.getServer();
        if (server == null) {
            approvals.finishChainExecution(id);
            admin.sendSystemMessage(Component.translatable("mcai.cmd.exec.server_not_ready"));
            CommandApprovalManager.completeQuietly(chain.future, "服务器未就绪");
            return 1;
        }

        // 找到请求者以确定执行上下文（请求者可能已离线，此时以控制台身份执行）
        ServerPlayer requester = findPlayerById(chain.requesterId, server);

        admin.sendSystemMessage(Component.translatable("mcai.cmd.exec.chain_approved", String.valueOf(id), chain.commands.size()));
        chainExecutor.executeApprovedChain(chain, requester, server, () -> approvals.finishChainExecution(id));
        return 1;
    }

    /**
     * 管理员拒绝命令链。
     */
    public int rejectChain(ServerPlayer admin, long id) {
        PendingChain chain = approvals.getChain(id);
        if (chain == null) {
            return 0;
        }
        admin.sendSystemMessage(Component.translatable("mcai.cmd.exec.chain_rejected", String.valueOf(id)));
        approvals.resolve(id, "[审批拒绝] 管理员拒绝了此命令链");
        return 1;
    }

    // ═══════════════════════════════════════════════════════════════
    // 玩家取消
    // ═══════════════════════════════════════════════════════════════

    /**
     * 玩家取消自己的待审批/执行中命令或命令链。
     */
    public int cancelByPlayer(ServerPlayer player, long id) {
        PendingCommand pending = approvals.getCommand(id);
        if (pending != null) {
            return cancelEntry(player, id, pending.requesterId,
                    "[玩家取消] " + player.getScoreboardName() + " 主动取消了此命令。请勿在本轮对话中再次尝试相同命令。",
                    "mcai.cmd.cancel.broadcast");
        }

        PendingChain chain = approvals.getChain(id);
        if (chain != null) {
            return cancelEntry(player, id, chain.requesterId,
                    "[玩家取消] " + player.getScoreboardName() + " 主动取消了此命令链。请勿在本轮对话中再次尝试相同命令。",
                    "mcai.cmd.cancel.chain_broadcast");
        }

        PendingChain running = approvals.getRunningChain(id);
        if (running != null) {
            return cancelEntry(player, id, running.requesterId,
                    "[玩家取消] " + player.getScoreboardName() + " 主动取消了此命令链。请勿在本轮对话中再次尝试相同命令。",
                    "mcai.cmd.cancel.chain_broadcast");
        }

        player.sendSystemMessage(Component.translatable("mcai.cmd.accept.invalid"));
        return 0;
    }

    private int cancelEntry(ServerPlayer player, long id, UUID requesterId, String resolveMsg, String broadcastKey) {
        if (!requesterId.equals(player.getUUID())) {
            player.sendSystemMessage(Component.translatable("mcai.cmd.cancel.not_owner"));
            return 0;
        }
        approvals.resolve(id, resolveMsg);
        String idText = String.valueOf(id);
        player.sendSystemMessage(Component.translatable("mcai.cmd.cancel.done", idText));
        MinecraftServer server = mod.getServer();
        if (server != null) {
            server.getPlayerList().broadcastSystemMessage(
                    Component.translatable(broadcastKey, player.getScoreboardName(), idText), false);
        }
        return 1;
    }

    /**
     * 玩家取消自己最近一条待审批命令（无参数时使用）。
     */
    public int cancelLatestByPlayer(ServerPlayer player) {
        Set<Long> ids = approvals.pendingIdsOf(player.getUUID());
        if (ids.isEmpty()) {
            player.sendSystemMessage(Component.translatable("mcai.cmd.cancel.none"));
            return 0;
        }

        long latestId = -1;
        long latestTime = 0;
        for (Long id : ids) {
            PendingCommand pending = approvals.getCommand(id);
            if (pending != null && pending.createdAt > latestTime) {
                latestTime = pending.createdAt;
                latestId = id;
            }
            PendingChain chain = approvals.getChain(id);
            if (chain != null && chain.createdAt > latestTime) {
                latestTime = chain.createdAt;
                latestId = id;
            }
        }

        if (latestId == -1) {
            player.sendSystemMessage(Component.translatable("mcai.cmd.cancel.none"));
            return 0;
        }

        if (ids.size() > 1) {
            player.sendSystemMessage(Component.translatable("mcai.cmd.cancel.multiple", ids.size(), String.valueOf(latestId)));
        }

        return cancelByPlayer(player, latestId);
    }

    /**
     * 玩家取消所有待审批/执行中的命令与命令链。
     */
    public int cancelAllByPlayer(ServerPlayer player) {
        String msg = "[玩家取消] " + player.getScoreboardName() + " 主动取消了此命令。请勿在本轮对话中再次尝试相同命令。";
        int count = approvals.cancelAll(player.getUUID(), msg);
        if (count == 0) {
            player.sendSystemMessage(Component.translatable("mcai.cmd.cancel.none"));
            return 0;
        }

        player.sendSystemMessage(Component.translatable("mcai.cmd.cancel.all_done", count));
        MinecraftServer server = mod.getServer();
        if (server != null) {
            server.getPlayerList().broadcastSystemMessage(
                    Component.translatable("mcai.cmd.cancel.all_broadcast", player.getScoreboardName(), count), false);
        }
        return count;
    }

    // ═══════════════════════════════════════════════════════════════
    // 静态工具
    // ═══════════════════════════════════════════════════════════════

    public static boolean isAdminOrConsole(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        if (p == null) return true;
        return isAdmin(p, src.getServer());
    }

    public static boolean isAdmin(ServerPlayer player, MinecraftServer server) {
        return server != null && server.getPlayerList().isOp(new NameAndId(player.getGameProfile()));
    }

    public static ServerPlayer findPlayerByName(String name, MinecraftServer server) {
        if (server == null) return null;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getScoreboardName().equalsIgnoreCase(name)) return p;
        }
        return null;
    }

    private static ServerPlayer findPlayerById(UUID playerId, MinecraftServer server) {
        if (server == null) return null;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getUUID().equals(playerId)) return p;
        }
        return null;
    }
}
