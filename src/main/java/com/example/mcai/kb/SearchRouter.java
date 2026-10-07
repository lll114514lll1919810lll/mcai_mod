package com.example.mcai.kb;

import com.example.mcai.config.ModConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 知识库搜索路由器 — 纯在线 Wiki 搜索。
 * 策略：仅通过 WikiSearchProvider 搜索在线 Wiki，不做本地兜底。
 *
 * <p>可靠性设计：
 * <ul>
 *   <li>超时立即 {@code future.cancel(true)} 中断在途任务，避免线程被长期占用；</li>
 *   <li>调用线程被中断时向外<b>保留中断状态</b>，不吞掉 InterruptedException；</li>
 *   <li>拒绝执行（并发上限 / 线程池饱和）转换为可识别的搜索失败结果，
 *       由上层统一提示「搜索暂时不可用」，而不是静默返回空结果或一直阻塞；</li>
 *   <li>线程池使用 {@link SynchronousQueue} + 归还式许可：卡死的线程不会让后续搜索
 *       排队堆积，连续超时后仍能继续发起搜索。</li>
 * </ul>
 */
public class SearchRouter implements SearchProvider {
    private static final Logger LOGGER = LoggerFactory.getLogger("MCAI-SearchRouter");

    /** 默认同时进行的 Wiki 调用数上限 */
    private static final int DEFAULT_MAX_CONCURRENT = 4;
    /** 默认工作线程上限（卡死线程的硬上限，超过则快速失败而不是无限堆线程） */
    private static final int DEFAULT_MAX_THREADS = 16;

    /** 受保护调用的失败类型 */
    private enum Failure { TIMEOUT, REJECTED, ERROR, INTERRUPTED }

    /** 受保护调用的结果：要么有值，要么带失败原因。 */
    private static final class Guarded<T> {
        final T value;
        final Failure failure;
        final String detail;

        private Guarded(T value, Failure failure, String detail) {
            this.value = value;
            this.failure = failure;
            this.detail = detail;
        }

        static <T> Guarded<T> ok(T value) { return new Guarded<>(value, null, null); }
        static <T> Guarded<T> failed(Failure f, String detail) { return new Guarded<>(null, f, detail); }

        /** 供上层展示的失败描述（不暴露 HTTP 状态等细节给玩家，仅用于日志与工具返回值）。 */
        String describe(String op) {
            String base = op + " " + (failure == null ? "ok" : failure.name().toLowerCase());
            return detail == null || detail.isBlank() ? base : base + " (" + detail + ")";
        }
    }

    private final SearchProvider wikiProvider;
    private final ExecutorService executor;
    private final Semaphore permits;
    private final long requestTimeoutMs;

    public SearchRouter(ModConfig config, SearchProvider wikiProvider) {
        this(wikiProvider, config.getWikiRequestTimeoutSeconds() * 1000L);
    }

    /** 测试用构造函数：使用默认并发与线程上限 */
    public SearchRouter(SearchProvider wikiProvider, long requestTimeoutMs) {
        this(wikiProvider, requestTimeoutMs, DEFAULT_MAX_CONCURRENT, DEFAULT_MAX_THREADS);
    }

    /** 测试用构造函数：可自定义并发与线程上限 */
    public SearchRouter(SearchProvider wikiProvider, long requestTimeoutMs,
                        int maxConcurrent, int maxThreads) {
        this.wikiProvider = wikiProvider;
        this.requestTimeoutMs = requestTimeoutMs;
        this.permits = new Semaphore(Math.max(1, maxConcurrent), true);
        int threads = Math.max(1, maxThreads);
        // core=0 + SynchronousQueue：空闲线程超时回收，全部忙时最多再新建到 threads 个，
        // 达到上限后直接拒绝（AbortPolicy），由 guardedCall 转成可识别的失败结果。
        this.executor = new ThreadPoolExecutor(0, threads, 60L, TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                r -> { Thread t = new Thread(r, "MCAI-SearchRouter"); t.setDaemon(true); return t; },
                new ThreadPoolExecutor.AbortPolicy());
    }

    @Override
    public String name() { return "wiki"; }

    @Override
    public boolean isAvailable() {
        return wikiProvider.isAvailable();
    }

    @Override
    public SearchResult search(String query, int maxResults) {
        if (query == null || query.isBlank()) {
            return SearchResult.empty(name(), true);
        }

        Guarded<SearchResult> guarded = guardedCall("search", () -> wikiProvider.search(query, maxResults));
        if (guarded.failure != null) {
            // 失败必须能与「搜到 0 条」区分：返回 error 结果，让上层放弃搜索并统一提示
            return SearchResult.error(name(), guarded.describe("search"));
        }

        SearchResult wiki = guarded.value;
        if (wiki != null && !wiki.isEmpty()) {
            LOGGER.debug("Wiki search hit for '{}' with {} results", query, wiki.items.size());
            return wiki;
        } else if (wiki != null && wiki.error != null) {
            LOGGER.warn("Wiki search returned error: {}", wiki.error);
            return wiki; // 返回错误结果，不要丢弃
        } else if (wiki != null) {
            LOGGER.debug("Wiki search for '{}' returned 0 results", query);
        }

        return SearchResult.empty(name(), true);
    }

    @Override
    public String read(String title) {
        if (title == null || title.isBlank()) return "标题为空";

        Guarded<String> guarded = guardedCall("read", () -> wikiProvider.read(title));
        if (guarded.failure != null) {
            return guarded.failure == Failure.TIMEOUT
                    ? "Wiki 读取超时: " + title
                    : "Wiki 读取失败: " + title;
        }

        String wiki = guarded.value;
        if (wiki != null && !wiki.contains("未找到")) return wiki;
        return wiki != null ? wiki : "未找到条目: " + title;
    }

    /**
     * 在受控线程池中执行一次 Wiki 调用：限制并发、施加超时、超时即中断，
     * 并把任何失败转成可识别的 {@link Guarded} 结果，绝不向上抛异常。
     */
    private <T> Guarded<T> guardedCall(String op, Callable<T> task) {
        if (!permits.tryAcquire()) {
            LOGGER.warn("Wiki {} rejected: concurrency limit reached", op);
            return Guarded.failed(Failure.REJECTED, "concurrency limit reached");
        }

        Future<T> future = null;
        try {
            future = executor.submit(task);
            return Guarded.ok(future.get(requestTimeoutMs, TimeUnit.MILLISECONDS));
        } catch (TimeoutException e) {
            cancelQuietly(future);
            LOGGER.warn("Wiki {} timeout after {}ms, task cancelled", op, requestTimeoutMs);
            return Guarded.failed(Failure.TIMEOUT, "timeout after " + requestTimeoutMs + "ms");
        } catch (RejectedExecutionException e) {
            LOGGER.warn("Wiki {} rejected: executor saturated", op);
            return Guarded.failed(Failure.REJECTED, "executor saturated");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            LOGGER.warn("Wiki {} failed: {}", op, cause.getMessage());
            return Guarded.failed(Failure.ERROR, cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName());
        } catch (InterruptedException e) {
            cancelQuietly(future);
            // 保留线程中断状态，交由上层决定是否终止
            Thread.currentThread().interrupt();
            LOGGER.warn("Wiki {} interrupted", op);
            return Guarded.failed(Failure.INTERRUPTED, "interrupted");
        } finally {
            permits.release();
        }
    }

    /** 取消并中断超时/被中断的任务，避免工作线程被长期占用。 */
    private static void cancelQuietly(Future<?> future) {
        if (future != null) {
            future.cancel(true);
        }
    }

    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException ignored) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public ExecutorService getExecutor() { return executor; }
}
