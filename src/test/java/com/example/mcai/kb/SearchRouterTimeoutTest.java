package com.example.mcai.kb;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SearchRouter 超时与过载可靠性测试（P1）。
 *
 * <p>覆盖：
 * <ul>
 *   <li>超时立即取消并中断在途任务，<b>连续超时后仍能继续搜索</b>；</li>
 *   <li>调用线程被中断时保留中断状态；</li>
 *   <li>拒绝执行（并发上限 / 线程池饱和）转换为可识别的搜索失败结果。</li>
 * </ul>
 */
class SearchRouterTimeoutTest {

    private SearchRouter router;

    @AfterEach
    void tearDown() {
        if (router != null) router.shutdown();
    }

    // ═══════════════════════════════════════════════════════════════
    // 连续超时不会耗尽搜索线程
    // ═══════════════════════════════════════════════════════════════

    @Test
    @Timeout(90)
    void consecutiveTimeouts_doNotExhaustSearchThreads() {
        // 线程上限 8 < 超时次数 20：若超时任务不被取消/回收，后续搜索必然失败
        StubProvider provider = new StubProvider(Map.of("slow", 5000L), Map.of());
        router = new SearchRouter(provider, 150L, 4, 8);

        for (int i = 0; i < 20; i++) {
            long t0 = System.nanoTime();
            SearchResult r = router.search("slow", 10);
            long elapsedMs = (System.nanoTime() - t0) / 1_000_000;

            assertNotNull(r.error, "超时必须返回可识别的失败结果（第 " + i + " 次）");
            assertTrue(r.isEmpty(), "超时结果不应包含条目");
            assertTrue(elapsedMs < 3000, "超时应及时返回，实际 " + elapsedMs + "ms");
        }

        // 连续 20 次超时之后，搜索仍然可用
        SearchResult ok = router.search("diamond", 10);
        assertNull(ok.error, "连续超时后仍应能正常搜索，实际错误: " + ok.error);
        assertFalse(ok.isEmpty(), "连续超时后仍应能拿到结果");
        assertEquals("diamond", ok.items.get(0).title);
    }

    @Test
    @Timeout(90)
    void consecutiveReadTimeouts_doNotExhaustSearchThreads() {
        StubProvider provider = new StubProvider(Map.of(), Map.of("SlowPage", 5000L));
        router = new SearchRouter(provider, 150L, 4, 8);

        for (int i = 0; i < 20; i++) {
            assertEquals("Wiki 读取超时: SlowPage", router.read("SlowPage"));
        }

        assertEquals("content:FastPage", router.read("FastPage"), "连续超时后读取仍应可用");
    }

    // ═══════════════════════════════════════════════════════════════
    // 中断状态保留
    // ═══════════════════════════════════════════════════════════════

    @Test
    @Timeout(30)
    void callerInterrupt_isPreserved() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        StubProvider provider = new StubProvider(Map.of("slow", 10_000L), Map.of());
        provider.entered = entered;
        // 超时足够长，唯一能让等待结束的就是调用线程被中断
        router = new SearchRouter(provider, 30_000L, 4, 4);

        AtomicReference<SearchResult> result = new AtomicReference<>();
        AtomicBoolean interruptPreserved = new AtomicBoolean(false);
        Thread caller = new Thread(() -> {
            result.set(router.search("slow", 10));
            interruptPreserved.set(Thread.currentThread().isInterrupted());
        });
        caller.setDaemon(true);
        caller.start();

        assertTrue(entered.await(5, TimeUnit.SECONDS), "provider 应已开始执行");
        caller.interrupt();
        caller.join(5000);

        assertFalse(caller.isAlive(), "被中断的调用应立即返回，而不是继续阻塞到超时");
        assertNotNull(result.get(), "应返回失败结果而不是向上抛异常");
        assertNotNull(result.get().error);
        assertTrue(interruptPreserved.get(), "调用线程的中断状态必须被保留");
    }

    // ═══════════════════════════════════════════════════════════════
    // 拒绝执行 → 可识别的失败结果
    // ═══════════════════════════════════════════════════════════════

    @Test
    @Timeout(30)
    void concurrencyLimitExceeded_returnsIdentifiableFailure() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        StubProvider provider = new StubProvider(Map.of(), Map.of());
        provider.entered = entered;
        provider.release = release;
        router = new SearchRouter(provider, 5000L, 1, 4); // 只允许 1 个并发调用

        Thread holder = new Thread(() -> router.search("block", 10));
        holder.setDaemon(true);
        holder.start();
        assertTrue(entered.await(5, TimeUnit.SECONDS), "占位请求应已进入 provider");

        // 并发额度已被占满：第二次调用必须立刻返回「可识别的失败」而不是阻塞或静默为空
        long t0 = System.nanoTime();
        SearchResult rejected = router.search("other", 10);
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000;

        assertNotNull(rejected.error, "拒绝执行必须转成可识别的失败结果");
        assertTrue(rejected.error.contains("concurrency") || rejected.error.contains("reject"),
                "失败原因应可识别，实际: " + rejected.error);
        assertTrue(elapsedMs < 1000, "拒绝应快速返回，实际 " + elapsedMs + "ms");

        release.countDown();
        holder.join(5000);
        assertFalse(holder.isAlive());
    }

    @Test
    @Timeout(30)
    void rejectedRead_returnsFailureMessage() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        StubProvider provider = new StubProvider(Map.of(), Map.of());
        provider.entered = entered;
        provider.release = release;
        router = new SearchRouter(provider, 5000L, 1, 4);

        Thread holder = new Thread(() -> router.search("block", 10));
        holder.setDaemon(true);
        holder.start();
        assertTrue(entered.await(5, TimeUnit.SECONDS));

        assertEquals("Wiki 读取失败: SomePage", router.read("SomePage"));

        release.countDown();
        holder.join(5000);
    }

    // ═══════════════════════════════════════════════════════════════
    // 正常路径不受影响（回归）
    // ═══════════════════════════════════════════════════════════════

    @Test
    @Timeout(30)
    void normalSearch_isUnaffected() {
        StubProvider provider = new StubProvider(Map.of(), Map.of());
        router = new SearchRouter(provider, 2000L, 4, 8);

        SearchResult r = router.search("diamond", 10);
        assertNull(r.error);
        assertFalse(r.isEmpty());
        assertEquals("diamond", r.items.get(0).title);

        assertNull(router.search(null, 10).error, "空查询仍返回普通空结果");
        assertTrue(router.search(null, 10).isEmpty());
        assertTrue(router.search("  ", 10).isEmpty());
    }

    // ═══════════════════════════════════════════════════════════════
    // Stub
    // ═══════════════════════════════════════════════════════════════

    /**
     * 可配置单次调用耗时的 provider。
     * 阻塞使用 {@code Thread.sleep}（可中断），用于验证超时取消确实释放了线程。
     */
    private static class StubProvider implements SearchProvider {
        private final Map<String, Long> searchDelays;
        private final Map<String, Long> readDelays;
        /** 非 null 时，调用会阻塞在此闩锁上（用于制造并发占用） */
        volatile CountDownLatch release;
        /** 每次 search 进入时倒计数一次 */
        volatile CountDownLatch entered;

        StubProvider(Map<String, Long> searchDelays, Map<String, Long> readDelays) {
            this.searchDelays = searchDelays;
            this.readDelays = readDelays;
        }

        @Override
        public String name() { return "wiki"; }

        @Override
        public boolean isAvailable() { return true; }

        @Override
        public SearchResult search(String query, int maxResults) {
            CountDownLatch e = entered;
            if (e != null) e.countDown();
            block(searchDelays.getOrDefault(query, 0L));
            return new SearchResult("wiki",
                    List.of(new SearchResult.Item(query, "summary", "", 1.0)), false);
        }

        @Override
        public String read(String title) {
            block(readDelays.getOrDefault(title, 0L));
            return "content:" + title;
        }

        private void block(long ms) {
            CountDownLatch r = release;
            try {
                if (r != null) {
                    r.await();
                    return;
                }
                if (ms > 0) Thread.sleep(ms);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("interrupted", ie);
            }
        }
    }
}
