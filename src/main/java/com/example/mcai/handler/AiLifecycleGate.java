package com.example.mcai.handler;

import java.util.concurrent.atomic.AtomicLong;

/**
 * AI 请求生命周期闸门 —— 用于隔离旧世界的 AI 回调。
 *
 * <p>问题背景：AI 请求在 worker 线程上可能耗时数十秒，期间玩家可能退出单人世界、
 * 切换到另一个世界或重启服务器。此时旧请求仍在返回，如果不加校验，回复会被广播到
 * <b>新世界</b>，并写入新世界的聊天日志与对话历史，造成跨世界数据污染。
 *
 * <p>机制：服务器每次启动/停止都会调用 {@link #advance()} 推进 generation。
 * AI 请求在提交时通过 {@link #capture()} 捕获当时的代号，在把结果写回聊天日志、
 * 对话历史或玩家消息之前用 {@link #runIfCurrent(long, Runnable)} 再次校验；
 * 代号不匹配说明请求属于旧生命周期，回调被直接丢弃。
 *
 * <p>本类只依赖 {@link AtomicLong}，可独立进行单元测试。
 */
public class AiLifecycleGate {

    private final AtomicLong generation = new AtomicLong(1);

    /** 当前生命周期代号。 */
    public long current() {
        return generation.get();
    }

    /** 请求提交时捕获当前代号。 */
    public long capture() {
        return generation.get();
    }

    /** 推进到新的生命周期（服务器启动 / 停止时调用），使所有在途请求失效。 */
    public long advance() {
        return generation.incrementAndGet();
    }

    /** 某个请求是否仍属于当前生命周期。 */
    public boolean isCurrent(long captured) {
        return generation.get() == captured;
    }

    /**
     * 仅当请求仍属于当前生命周期时才执行回调。
     *
     * @return true 表示回调已执行；false 表示旧请求已被丢弃
     */
    public boolean runIfCurrent(long captured, Runnable action) {
        if (!isCurrent(captured)) return false;
        if (action != null) action.run();
        return true;
    }
}
