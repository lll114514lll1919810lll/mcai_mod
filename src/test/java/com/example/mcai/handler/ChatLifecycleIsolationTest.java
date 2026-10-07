package com.example.mcai.handler;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AI 回复跨世界隔离测试（P1）。
 *
 * <p>复刻 {@code ChatHandler} 的聊天主流程写回路径：AI 请求在提交时用
 * {@link AiLifecycleGate#capture()} 捕获服务器生命周期代号，在把结果写入
 * <b>聊天日志、对话历史、玩家消息</b>之前用 {@link AiLifecycleGate#runIfCurrent}
 * 再校验一次。世界切换（退出单人世界 / 重启服务器）会推进代号，
 * 使旧世界的回复被整体丢弃。
 */
class ChatLifecycleIsolationTest {

    /**
     * 模拟一个世界里的全部可写状态与写回动作。
     * 与 ChatHandler 中的三个写入目标一一对应：chatLog.add / history / player.sendSystemMessage。
     */
    private static final class WorldState {
        final ChatLog chatLog = new ChatLog();
        final Map<UUID, List<String>> history = new ConcurrentHashMap<>();
        final AtomicInteger playerMessages = new AtomicInteger();

        void writeAiReply(UUID playerId, String playerName, String reply) {
            chatLog.add("AI → " + playerName, reply);
            history.computeIfAbsent(playerId, k -> new ArrayList<>()).add(reply);
            playerMessages.incrementAndGet();
        }

        int historySize(UUID playerId) {
            return history.getOrDefault(playerId, List.of()).size();
        }
    }

    @Test
    void oldWorldReply_isDiscarded_afterWorldSwitch() {
        AiLifecycleGate gate = new AiLifecycleGate();
        WorldState world = new WorldState();
        UUID playerId = UUID.randomUUID();

        // 玩家在旧世界发起 AI 请求，worker 线程捕获当时的生命周期代号
        long captured = gate.capture();

        // 玩家退出世界 / 服务器重启：SERVER_STOPPING + SERVER_STARTED 推进代号
        gate.advance();

        // 旧请求此刻才返回，尝试写回
        boolean applied = gate.runIfCurrent(captured,
                () -> world.writeAiReply(playerId, "Steve", "旧世界的回复"));

        assertFalse(applied, "旧世界的回复必须被丢弃");
        assertEquals("", world.chatLog.peek(), "聊天日志不得写入旧世界回复");
        assertEquals(0, world.historySize(playerId), "对话历史不得写入旧世界回复");
        assertEquals(0, world.playerMessages.get(), "玩家消息不得包含旧世界回复");
    }

    @Test
    void newWorldRequest_isStillApplied() {
        AiLifecycleGate gate = new AiLifecycleGate();
        WorldState world = new WorldState();
        UUID playerId = UUID.randomUUID();

        // 世界切换之后发起的新请求
        gate.advance();
        long captured = gate.capture();

        boolean applied = gate.runIfCurrent(captured,
                () -> world.writeAiReply(playerId, "Steve", "新世界的回复"));

        assertTrue(applied, "新世界的回复必须正常写入");
        assertTrue(world.chatLog.peek().contains("新世界的回复"));
        assertEquals(1, world.historySize(playerId));
        assertEquals(1, world.playerMessages.get());
    }

    @Test
    void repeatedWorldSwitches_invalidateAllOlderRequests() {
        AiLifecycleGate gate = new AiLifecycleGate();
        WorldState world = new WorldState();
        UUID playerId = UUID.randomUUID();

        long req1 = gate.capture();       // 世界 1
        gate.advance();                   // → 世界 2
        long req2 = gate.capture();
        gate.advance();                   // → 世界 3
        long req3 = gate.capture();

        assertFalse(gate.runIfCurrent(req1, () -> world.writeAiReply(playerId, "Steve", "r1")));
        assertFalse(gate.runIfCurrent(req2, () -> world.writeAiReply(playerId, "Steve", "r2")));
        assertTrue(gate.runIfCurrent(req3, () -> world.writeAiReply(playerId, "Steve", "r3")));

        assertEquals(1, world.playerMessages.get(), "只有当前世界的回复可以写入");
        assertEquals(1, world.historySize(playerId));
        String log = world.chatLog.peek();
        assertTrue(log.contains("r3"));
        assertFalse(log.contains("r1"), "旧请求 r1 不得进入聊天日志");
        assertFalse(log.contains("r2"), "旧请求 r2 不得进入聊天日志");
    }

    @Test
    void consoleReply_fromOldWorld_isDiscarded() {
        AiLifecycleGate gate = new AiLifecycleGate();
        WorldState world = new WorldState();

        long captured = gate.capture();
        gate.advance();

        boolean applied = gate.runIfCurrent(captured,
                () -> world.chatLog.add("AI → 控制台", "旧控制台回复"));

        assertFalse(applied);
        assertEquals("", world.chatLog.peek(), "控制台回复同样受生命周期闸门保护");
    }

    @Test
    void runIfCurrent_doesNotInvokeActionForStaleGeneration() {
        AiLifecycleGate gate = new AiLifecycleGate();
        AtomicBoolean ran = new AtomicBoolean(false);

        long captured = gate.capture();
        gate.advance();

        assertFalse(gate.runIfCurrent(captured, () -> ran.set(true)));
        assertFalse(ran.get(), "过期请求的动作函数绝不能被调用");
    }

    @Test
    void gateSemantics() {
        AiLifecycleGate gate = new AiLifecycleGate();
        long first = gate.current();
        assertEquals(first, gate.capture());

        long second = gate.advance();
        assertTrue(second > first);
        assertEquals(second, gate.current());
        assertTrue(gate.isCurrent(second));
        assertFalse(gate.isCurrent(first));

        // 同一代内多次捕获应当相等，并且都有效
        long a = gate.capture();
        long b = gate.capture();
        assertEquals(a, b);
        assertTrue(gate.isCurrent(a));
        assertTrue(gate.isCurrent(b));

        // 允许空动作（防御性）
        assertTrue(gate.runIfCurrent(gate.capture(), null));
    }
}
