package com.example.mcai.handler;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec2;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 命令审批状态管理器。
 *
 * <p>统一持有全局递增 ID、待审批映射（命令 / 命令链）以及「玩家 → 待审批 ID」索引，
 * 并提供<b>唯一的清理入口</b> {@link #resolve(long, String)}，保证超时、拒绝、
 * 断连、取消四条竞态路径都走同一套语义：移除 ID、移除玩家索引、完成 future、
 * 必要时中断执行线程，绝不遗留悬挂状态。
 *
 * <p>本类不含任何 Minecraft 逻辑（仅在构造 {@link CommandExecutionService.PendingCommand}
 * 时透传可为 null 的上下文引用），因此可脱离服务端进行单元测试。
 */
public class CommandApprovalManager {

    private final AtomicLong idGenerator = new AtomicLong(1);

    private final ConcurrentMap<Long, CommandExecutionService.PendingCommand> pendingById = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, CommandExecutionService.PendingChain> pendingChains = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, CommandExecutionService.PendingChain> runningChains = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Set<Long>> pendingByPlayer = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Set<Long>> runningByPlayer = new ConcurrentHashMap<>();

    /** 分配下一个全局唯一 ID（单调递增，不会因审批/删除而漂移）。 */
    public long nextId() {
        return idGenerator.getAndIncrement();
    }

    // ═══════════════════════════════════════════════════════════════
    // 注册
    // ═══════════════════════════════════════════════════════════════

    public CommandExecutionService.PendingCommand registerCommand(UUID requesterId, String requesterName,
                                                                  String command, ServerLevel level,
                                                                  BlockPos pos, Vec2 rot) {
        long id = nextId();
        CommandExecutionService.PendingCommand pending = new CommandExecutionService.PendingCommand(
                id, requesterId, requesterName, command, level, pos, rot);
        pendingById.put(id, pending);
        index(requesterId, id);
        return pending;
    }

    public CommandExecutionService.PendingChain registerChain(UUID requesterId, String requesterName,
                                                              List<String> commands, int intervalSeconds) {
        long id = nextId();
        CommandExecutionService.PendingChain chain = new CommandExecutionService.PendingChain(
                id, requesterId, requesterName, commands, intervalSeconds);
        pendingChains.put(id, chain);
        index(requesterId, id);
        return chain;
    }

    private void index(UUID playerId, long id) {
        if (playerId == null) return;
        pendingByPlayer.computeIfAbsent(playerId, k -> ConcurrentHashMap.newKeySet()).add(id);
    }

    private void deindex(UUID playerId, long id) {
        if (playerId == null) return;
        Set<Long> set = pendingByPlayer.get(playerId);
        if (set == null) return;
        set.remove(id);
        if (set.isEmpty()) pendingByPlayer.remove(playerId, set);
    }

    private void deindexRunning(UUID playerId, long id) {
        if (playerId == null) return;
        Set<Long> set = runningByPlayer.get(playerId);
        if (set == null) return;
        set.remove(id);
        if (set.isEmpty()) runningByPlayer.remove(playerId, set);
    }

    // ═══════════════════════════════════════════════════════════════
    // 查询
    // ═══════════════════════════════════════════════════════════════

    public CommandExecutionService.PendingCommand getCommand(long id) { return pendingById.get(id); }

    public CommandExecutionService.PendingChain getChain(long id) { return pendingChains.get(id); }

    public CommandExecutionService.PendingChain getRunningChain(long id) { return runningChains.get(id); }

    public boolean isRunningChain(long id) { return runningChains.containsKey(id); }

    public boolean isPending(long id) { return pendingById.containsKey(id) || pendingChains.containsKey(id); }

    /** 某玩家当前待审批的 ID 集合（只读快照）。 */
    public Set<Long> pendingIdsOf(UUID playerId) {
        Set<Long> ids = pendingByPlayer.get(playerId);
        return ids == null ? Set.of() : Set.copyOf(ids);
    }

    public int totalPendingCount() { return pendingById.size() + pendingChains.size(); }

    public List<CommandExecutionService.PendingCommand> commandsOf(UUID playerId) {
        List<CommandExecutionService.PendingCommand> list = new ArrayList<>();
        for (Long id : pendingIdsOf(playerId)) {
            CommandExecutionService.PendingCommand p = pendingById.get(id);
            if (p != null) list.add(p);
        }
        list.sort(Comparator.comparingLong(p -> p.createdAt));
        return list;
    }

    public List<CommandExecutionService.PendingCommand> allCommands() {
        if (pendingById.isEmpty()) return List.of();
        List<CommandExecutionService.PendingCommand> list = new ArrayList<>(pendingById.values());
        list.sort(Comparator.comparingLong(p -> p.createdAt));
        return list;
    }

    public List<CommandExecutionService.PendingChain> chainsOf(UUID playerId) {
        List<CommandExecutionService.PendingChain> list = new ArrayList<>();
        for (Long id : pendingIdsOf(playerId)) {
            CommandExecutionService.PendingChain c = pendingChains.get(id);
            if (c != null) list.add(c);
        }
        list.sort(Comparator.comparingLong(c -> c.createdAt));
        return list;
    }

    public List<CommandExecutionService.PendingChain> allChains() {
        if (pendingChains.isEmpty()) return List.of();
        List<CommandExecutionService.PendingChain> list = new ArrayList<>(pendingChains.values());
        list.sort(Comparator.comparingLong(c -> c.createdAt));
        return list;
    }

    /**
     * 将已批准的命令链从待审批状态转入执行中跟踪集合，使其在执行期间仍可被取消或断线中断。
     */
    public CommandExecutionService.PendingChain startChainExecution(long id) {
        CommandExecutionService.PendingChain chain = removeChain(id);
        if (chain != null) {
            runningChains.put(id, chain);
            if (chain.requesterId != null) {
                runningByPlayer.computeIfAbsent(chain.requesterId, k -> ConcurrentHashMap.newKeySet()).add(id);
            }
        }
        return chain;
    }

    /** 命令链执行完成后从执行中跟踪集合移除。 */
    public void finishChainExecution(long id) {
        CommandExecutionService.PendingChain chain = runningChains.remove(id);
        if (chain != null) {
            deindexRunning(chain.requesterId, id);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // 清理（唯一入口）
    // ═══════════════════════════════════════════════════════════════

    /**
     * 统一清理入口：移除 ID、移除玩家索引、完成 future，命令链额外中断执行线程。
     * 超时 / 拒绝 / 断连 / 取消一律走此方法，避免状态残留。
     *
     * @return true 表示确实清理掉了一个待审批或执行中的条目
     */
    public boolean resolve(long id, String result) {
        CommandExecutionService.PendingCommand cmd = removeCommand(id);
        if (cmd != null) {
            completeQuietly(cmd.future, result);
            return true;
        }
        CommandExecutionService.PendingChain chain = removeChain(id);
        if (chain != null) {
            interruptChain(chain);
            completeQuietly(chain.future, result);
            return true;
        }
        CommandExecutionService.PendingChain running = runningChains.remove(id);
        if (running != null) {
            deindexRunning(running.requesterId, id);
            interruptChain(running);
            completeQuietly(running.future, result);
            return true;
        }
        return false;
    }

    /** 移除单条命令的占位与索引（不改动 future，供批准/拒绝路径使用）。 */
    public CommandExecutionService.PendingCommand removeCommand(long id) {
        CommandExecutionService.PendingCommand pending = pendingById.remove(id);
        if (pending != null) deindex(pending.requesterId, id);
        return pending;
    }

    /** 移除命令链的占位与索引（不改动 future，供批准路径使用）。 */
    public CommandExecutionService.PendingChain removeChain(long id) {
        CommandExecutionService.PendingChain chain = pendingChains.remove(id);
        if (chain != null) deindex(chain.requesterId, id);
        return chain;
    }

    /** 幂等完成 future：已完成/已取消则忽略。 */
    public static void completeQuietly(CompletableFuture<String> future, String value) {
        if (future != null && !future.isDone()) {
            future.complete(value);
        }
    }

    /** 若命令链正在执行，中断其执行线程。 */
    public static void interruptChain(CommandExecutionService.PendingChain chain) {
        if (chain != null && chain.executing && chain.executionThread != null) {
            chain.executionThread.interrupt();
        }
    }

    /**
     * 玩家断线清理：取消该玩家全部待审批及执行中的项，释放其占用的所有索引。
     *
     * @return 被清理的条目数量
     */
    public int cleanupPlayer(UUID playerId) {
        return resolveAllForPlayer(playerId, "[Approval cancelled] Requester disconnected");
    }

    /** 取消某玩家全部待审批及执行中的项（玩家主动 /aicancel all），使用玩家取消文案。 */
    public int cancelAll(UUID playerId, String result) {
        return resolveAllForPlayer(playerId, result);
    }

    private int resolveAllForPlayer(UUID playerId, String result) {
        if (playerId == null) return 0;
        Set<Long> pendingIds = pendingByPlayer.get(playerId);
        Set<Long> runningIds = runningByPlayer.get(playerId);
        if ((pendingIds == null || pendingIds.isEmpty()) && (runningIds == null || runningIds.isEmpty())) {
            return 0;
        }
        Set<Long> allIds = new java.util.HashSet<>();
        if (pendingIds != null) allIds.addAll(pendingIds);
        if (runningIds != null) allIds.addAll(runningIds);
        int count = 0;
        for (Long id : allIds) {
            if (resolve(id, result)) count++;
        }
        // 兜底：确保索引一定被清空
        pendingByPlayer.remove(playerId);
        runningByPlayer.remove(playerId);
        return count;
    }
}
