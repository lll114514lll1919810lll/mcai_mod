package com.example.mcai.behavior;

import com.example.mcai.config.ModConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PenaltyHistory JSON 转义与磁盘持久化单元测试。
 */
class PenaltyHistoryTest {

    @TempDir
    Path tempDir;

    @Test
    void getJson_escapesQuotesBackslashesAndNewlines() {
        Path file = tempDir.resolve("penalties.json");
        PenaltyHistory history = new PenaltyHistory(new ModConfig(), file);
        history.addEvent(new PenaltyEvent(
                "Steve",
                "说了 \"违禁词\" \\ 测试\n第二行",
                -20,
                -20,
                PenaltyEvent.PenaltyAction.WARN,
                -1,
                1
        ));
        // SCORE_ONLY 不应出现在 getJson() 输出中
        history.addEvent(new PenaltyEvent(
                "Alex",
                "仅扣分",
                -10,
                -10,
                PenaltyEvent.PenaltyAction.SCORE_ONLY,
                -1,
                1
        ));

        String output = history.getJson();
        assertFalse(output.isEmpty());
        int arrayStart = output.indexOf('[');
        assertTrue(arrayStart >= 0, "应包含 JSON 数组");
        JsonArray arr = JsonParser.parseString(output.substring(arrayStart)).getAsJsonArray();
        assertEquals(1, arr.size());

        JsonObject item = arr.get(0).getAsJsonObject();
        assertEquals("Steve", item.get("player").getAsString());
        assertEquals("warn", item.get("action").getAsString());
        assertEquals(-20, item.get("score").getAsInt());
        assertEquals("说了 \"违禁词\" \\ 测试\n第二行", item.get("reason").getAsString());
    }

    @Test
    void saveAndLoad_roundTripsPersistedEvents() {
        Path file = tempDir.resolve("penalties.json");
        ModConfig cfg = new ModConfig();
        PenaltyHistory writer = new PenaltyHistory(cfg, file);
        writer.advanceCycle();
        writer.addEvent(new PenaltyEvent("Steve", "spam", -20, -20, PenaltyEvent.PenaltyAction.WARN, -1, 1));
        writer.addEvent(new PenaltyEvent("Alex", "griefing", -30, -60, PenaltyEvent.PenaltyAction.KICK, 7, 1));
        writer.save();

        PenaltyHistory reader = new PenaltyHistory(cfg, file);
        String summary = reader.getSummary();
        assertTrue(summary.contains("Steve"));
        assertTrue(summary.contains("Alex"));
        assertTrue(summary.contains("审批ID:7"));
    }
}
