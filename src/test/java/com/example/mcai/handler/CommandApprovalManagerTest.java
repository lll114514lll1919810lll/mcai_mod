package com.example.mcai.handler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 命令审批状态管理测试（P0）。
 *
 * <p>核心目标：超时、拒绝、断线、取消四条竞态路径都通过统一的
 * {@link CommandApprovalManager#resolve(long, String)} 清理，
 * <b>无论如何竞争都不会遗留待审批条目</b>（ID、玩家索引、future 全部释放）。
 */
class CommandApprovalManagerTest {

    private CommandApprovalManager mgr;

    @BeforeEach
    void setUp() {
        mgr = new CommandApprovalManager();
    }

    private CommandExecutionService.PendingCommand newCommand(UUID playerId) {
        return mgr.registerCommand(playerId, "TestPlayer", "give @a diamond", null, null, null);
    }

    private CommandExecutionService.PendingChain newChain(UUID playerId) {
        return mgr.registerChain(playerId, "TestPlayer", List.of("give @a diamond", "tp @a 0 0 0"), 0);
    }

    // ═══════════════════════════════════════════════════════════════
    // ID 分配
    // ═══════════════════════════════════════════════════════════════

    @Test
    void ids_areGloballyUniqueAndMonotonic() {
        UUID pid = UUID.randomUUID();
        long a = newCommand(pid).id;
        long b = newChain(pid).id;
        long c = newCommand(pid).id;
        assertTrue(b > a && c > b, "ID 必须全局单调递增，命令与命令链共用同一序列");
    }

    @Test
    void ids_areNotReusedAfterRemoval() {
        UUID pid = UUID.randomUUID();
        long first = newCommand(pid).id;
        assertTrue(mgr.resolve(first, "cancelled"));
        long second = newCommand(pid).id;
        assertNotEquals(first, second, "已清理的 ID 不能被重新分配");
    }

    @Test
    void removeCommand_doesNotRemoveChain() {
        UUID pid = UUID.randomUUID();
        long chainId = newChain(pid).id;
        assertNull(mgr.removeCommand(chainId), "命令与命令链使用独立映射");
        assertNotNull(mgr.getChain(chainId));
    }

    // ═══════════════════════════════════════════════════════════════
    // 统一清理
    // ═══════════════════════════════════════════════════════════════

    @Test
    void resolve_cleansIdPlayerIndexAndFuture() {
        UUID pid = UUID.randomUUID();
        var cmd = newCommand(pid);

        assertEquals(1, mgr.totalPendingCount());
        assertEquals(Set.of(cmd.id), mgr.pendingIdsOf(pid));
        assertTrue(mgr.isPending(cmd.id));

        assertTrue(mgr.resolve(cmd.id, "timed out"));

        assertEquals("timed out", cmd.future.join());
        assertEquals(0, mgr.totalPendingCount(), "不允许残留待审批条目");
        assertTrue(mgr.pendingIdsOf(pid).isEmpty(), "不允许残留玩家索引");
        assertFalse(mgr.isPending(cmd.id));
    }

    @Test
    void resolve_cleansChainAsWell() {
        UUID pid = UUID.randomUUID();
        var chain = newChain(pid);

        assertTrue(mgr.resolve(chain.id, "timed out"));

        assertEquals("timed out", chain.future.join());
        assertEquals(0, mgr.totalPendingCount());
        assertTrue(mgr.pendingIdsOf(pid).isEmpty());
    }

    @Test
    void resolve_isIdempotent_secondCallLoses() {
        UUID pid = UUID.randomUUID();
        var cmd = newCommand(pid);

        assertTrue(mgr.resolve(cmd.id, "timeout"));
        assertFalse(mgr.resolve(cmd.id, "rejected"), "第二次清理必须失败，避免重复完成 future");
        assertEquals("timeout", cmd.future.join(), "先到者胜出，结果不会被覆盖");
    }

    @Test
    void resolve_unknownIdReturnsFalse() {
        assertFalse(mgr.resolve(9999L, "nothing"));
    }

    // ═══════════════════════════════════════════════════════════════
    // 竞态：超时 vs 拒绝（多人同时清理同一个 ID）
    // ═══════════════════════════════════════════════════════════════

    @Test
    @Timeout(30)
    void race_timeoutVsReject_exactlyOneWinner_andNoResidue() throws Exception {
        for (int round = 0; round < 200; round++) {
            UUID pid = UUID.randomUUID();
            var cmd = newCommand(pid);

            CountDownLatch start = new CountDownLatch(1);
            AtomicInteger winners = new AtomicInteger();
            Runnable timeout = () -> {
                await(start);
                if (mgr.resolve(cmd.id, "timeout")) winners.incrementAndGet();
            };
            Runnable reject = () -> {
                await(start);
                if (mgr.resolve(cmd.id, "rejected")) winners.incrementAndGet();
            };

            Thread t1 = new Thread(timeout);
            Thread t2 = new Thread(reject);
            t1.start();
            t2.start();
            start.countDown();
            t1.join(5000);
            t2.join(5000);

            assertEquals(1, winners.get(), "必须恰好只有一个路径清理成功（轮次 " + round + "）");
            assertEquals(0, mgr.totalPendingCount(), "不允许残留（轮次 " + round + ")");
            assertTrue(mgr.pendingIdsOf(pid).isEmpty(), "不允许残留索引（轮次 " + round + ")");
            assertTrue(cmd.future.isDone());
        }
    }

    @Test
    @Timeout(30)
    void race_disconnectVsCancel_noResidue() throws Exception {
        for (int round = 0; round < 200; round++) {
            UUID pid = UUID.randomUUID();
            var cmd = newCommand(pid);
            var chain = newChain(pid);
            assertEquals(2, mgr.totalPendingCount());

            CountDownLatch start = new CountDownLatch(1);
            Runnable disconnect = () -> { await(start); mgr.cleanupPlayer(pid); };
            Runnable cancel = () -> { await(start); mgr.cancelAll(pid, "player cancelled"); };

            Thread t1 = new Thread(disconnect);
            Thread t2 = new Thread(cancel);
            t1.start();
            t2.start();
            start.countDown();
            t1.join(5000);
            t2.join(5000);

            assertEquals(0, mgr.totalPendingCount(), "断线与取消竞争后不允许残留（轮次 " + round + ")");
            assertTrue(mgr.pendingIdsOf(pid).isEmpty());
            assertTrue(cmd.future.isDone());
            assertTrue(chain.future.isDone());
        }
    }

    @Test
    @Timeout(30)
    void race_manyThreadsResolveSameId_singleWinner() throws Exception {
        for (int round = 0; round < 50; round++) {
            UUID pid = UUID.randomUUID();
            var cmd = newCommand(pid);

            int n = 8;
            CountDownLatch start = new CountDownLatch(1);
            AtomicInteger winners = new AtomicInteger();
            Thread[] threads = new Thread[n];
            for (int i = 0; i < n; i++) {
                threads[i] = new Thread(() -> {
                    await(start);
                    if (mgr.resolve(cmd.id, "winner")) winners.incrementAndGet();
                });
                threads[i].start();
            }
            start.countDown();
            for (Thread t : threads) t.join(5000);

            assertEquals(1, winners.get(), "8 个线程竞争同一 ID，只能有一个成功（轮次 " + round + ")");
            assertEquals(0, mgr.totalPendingCount());
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // 断线 / 取消
    // ═══════════════════════════════════════════════════════════════

    @Test
    void cleanupPlayer_completesAllFuturesAndClearsIndex() {
        UUID pid = UUID.randomUUID();
        var cmd1 = newCommand(pid);
        var cmd2 = newCommand(pid);
        var chain = newChain(pid);

        assertEquals(3, mgr.totalPendingCount());
        assertEquals(3, mgr.cleanupPlayer(pid));

        assertEquals(0, mgr.totalPendingCount());
        assertTrue(mgr.pendingIdsOf(pid).isEmpty());
        assertTrue(cmd1.future.join().contains("disconnected"));
        assertTrue(cmd2.future.join().contains("disconnected"));
        assertTrue(chain.future.join().contains("disconnected"));
    }

    @Test
    void cleanupPlayer_leavesOtherPlayersUntouched() {
        UUID victim = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        var victimCmd = newCommand(victim);
        var otherCmd = newCommand(other);

        mgr.cleanupPlayer(victim);

        assertFalse(mgr.isPending(victimCmd.id));
        assertTrue(mgr.isPending(otherCmd.id), "其他玩家的待审批项不能被误清理");
        assertEquals(1, mgr.totalPendingCount());
    }

    @Test
    void cleanupPlayer_unknownPlayerIsNoop() {
        assertEquals(0, mgr.cleanupPlayer(UUID.randomUUID()));
    }

    @Test
    void cancelAll_removesCommandsAndChains() {
        UUID pid = UUID.randomUUID();
        newCommand(pid);
        newCommand(pid);
        newChain(pid);

        assertEquals(3, mgr.cancelAll(pid, "player cancelled"));
        assertEquals(0, mgr.totalPendingCount());
        assertTrue(mgr.pendingIdsOf(pid).isEmpty());
    }

    @Test
    void repeatedCleanup_isSafe() {
        UUID pid = UUID.randomUUID();
        newCommand(pid);
        assertEquals(1, mgr.cleanupPlayer(pid));
        assertEquals(0, mgr.cleanupPlayer(pid), "重复清理必须是安全的空操作");
        assertEquals(0, mgr.cancelAll(pid, "x"));
        assertEquals(0, mgr.totalPendingCount());
    }

    // ═══════════════════════════════════════════════════════════════
    // 命令链执行中断
    // ═══════════════════════════════════════════════════════════════

    @Test
    @Timeout(20)
    void resolve_interruptsRunningChainExecution() throws Exception {
        UUID pid = UUID.randomUUID();
        var chain = newChain(pid);

        AtomicBoolean interrupted = new AtomicBoolean(false);
        CountDownLatch started = new CountDownLatch(1);
        Thread runner = new Thread(() -> {
            chain.executionThread = Thread.currentThread();
            chain.executing = true;
            started.countDown();
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                interrupted.set(true);
                Thread.currentThread().interrupt();
            }
        });
        runner.setDaemon(true);
        runner.start();

        assertTrue(started.await(5, TimeUnit.SECONDS));
        assertTrue(chain.executing);

        assertTrue(mgr.resolve(chain.id, "player cancelled"));
        runner.join(5000);

        assertTrue(interrupted.get(), "取消/超时应中断正在执行的命令链线程");
        assertEquals(0, mgr.totalPendingCount());
    }

    @Test
    @Timeout(20)
    void runningChain_canBeInterruptedByResolveAndCleanupPlayerAfterApproval() throws Exception {
        UUID pid = UUID.randomUUID();
        var chain1 = newChain(pid);
        var chain2 = newChain(pid);

        assertSame(chain1, mgr.startChainExecution(chain1.id));
        assertSame(chain2, mgr.startChainExecution(chain2.id));
        assertEquals(0, mgr.totalPendingCount(), "已批准开始执行的链不应出现在待审批队列中");
        assertTrue(mgr.isRunningChain(chain1.id));
        assertSame(chain1, mgr.getRunningChain(chain1.id));

        AtomicBoolean interrupted1 = new AtomicBoolean(false);
        AtomicBoolean interrupted2 = new AtomicBoolean(false);
        CountDownLatch started = new CountDownLatch(2);

        Thread t1 = startSleepingChainThread(chain1, started, interrupted1);
        Thread t2 = startSleepingChainThread(chain2, started, interrupted2);
        assertTrue(started.await(5, TimeUnit.SECONDS));

        assertTrue(mgr.resolve(chain1.id, "player cancelled"));
        t1.join(5000);
        assertTrue(interrupted1.get(), "执行中的命令链仍应能被 resolve() 中断");
        assertFalse(mgr.isRunningChain(chain1.id));

        assertEquals(1, mgr.cleanupPlayer(pid), "玩家断线应中断其所有仍在执行中的命令链");
        t2.join(5000);
        assertTrue(interrupted2.get());
        assertFalse(mgr.isRunningChain(chain2.id));
    }

    @Test
    void finishChainExecution_clearsRunningState() {
        UUID pid = UUID.randomUUID();
        var chain = newChain(pid);
        assertNotNull(mgr.startChainExecution(chain.id));
        assertTrue(mgr.isRunningChain(chain.id));

        mgr.finishChainExecution(chain.id);
        assertFalse(mgr.isRunningChain(chain.id));
        assertNull(mgr.getRunningChain(chain.id));
        assertEquals(0, mgr.cleanupPlayer(pid));
    }

    private static Thread startSleepingChainThread(CommandExecutionService.PendingChain chain,
                                                 CountDownLatch started,
                                                 AtomicBoolean interrupted) {
        Thread t = new Thread(() -> {
            started.countDown();
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                interrupted.set(true);
                Thread.currentThread().interrupt();
            }
        });
        t.setDaemon(true);
        chain.executionThread = t;
        chain.executing = true;
        t.start();
        return t;
    }

    @Test
    void interruptChain_isNoopWhenNotExecuting() {
        UUID pid = UUID.randomUUID();
        var chain = newChain(pid);
        assertFalse(chain.executing);
        assertDoesNotThrow(() -> CommandApprovalManager.interruptChain(chain));
        assertDoesNotThrow(() -> CommandApprovalManager.interruptChain(null));
    }

    @Test
    void completeQuietly_isIdempotent() {
        var f = new java.util.concurrent.CompletableFuture<String>();
        CommandApprovalManager.completeQuietly(f, "first");
        CommandApprovalManager.completeQuietly(f, "second");
        assertEquals("first", f.join());
        assertDoesNotThrow(() -> CommandApprovalManager.completeQuietly(null, "x"));
    }

    // ═══════════════════════════════════════════════════════════════
    // 查询
    // ═══════════════════════════════════════════════════════════════

    @Test
    void queries_returnSortedAndScopedResults() {
        UUID pid = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        newCommand(pid);
        newCommand(pid);
        newCommand(other);
        newChain(pid);

        assertEquals(2, mgr.commandsOf(pid).size());
        assertEquals(1, mgr.chainsOf(pid).size());
        assertEquals(3, mgr.allCommands().size());
        assertEquals(1, mgr.allChains().size());
        assertEquals(4, mgr.totalPendingCount());

        List<CommandExecutionService.PendingCommand> sorted = mgr.commandsOf(pid);
        assertTrue(sorted.get(0).createdAt <= sorted.get(1).createdAt, "结果应按创建时间排序");
    }

    @Test
    void queries_onEmptyManagerReturnEmpty() {
        UUID pid = UUID.randomUUID();
        assertTrue(mgr.commandsOf(pid).isEmpty());
        assertTrue(mgr.chainsOf(pid).isEmpty());
        assertTrue(mgr.allCommands().isEmpty());
        assertTrue(mgr.allChains().isEmpty());
        assertTrue(mgr.pendingIdsOf(pid).isEmpty());
        assertEquals(0, mgr.totalPendingCount());
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
