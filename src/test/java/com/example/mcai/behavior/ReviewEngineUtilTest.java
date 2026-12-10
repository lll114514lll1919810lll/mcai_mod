package com.example.mcai.behavior;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ReviewEngine UTF-8 安全分片工具单元测试。
 */
class ReviewEngineUtilTest {

    @Test
    void splitUtf8Safely_neverSplitsMultibyteChineseOrEmoji() {
        String text = "ab你好世界😀测试结束";
        List<String> chunks = ReviewEngine.splitUtf8Safely(text, 5);

        assertTrue(chunks.size() > 1);
        for (String chunk : chunks) {
            assertTrue(chunk.getBytes(StandardCharsets.UTF_8).length <= 5,
                    "分片字节数不能超过上限: " + chunk);
            assertFalse(chunk.contains("\uFFFD"), "不能产生 UTF-8 替换字符 U+FFFD");
        }
        assertEquals(text, String.join("", chunks));
    }

    @Test
    void splitUtf8Safely_handlesExactByteLimitWithoutSplitting() {
        String text = "纯中文内容测试";
        int bytes = text.getBytes(StandardCharsets.UTF_8).length;
        List<String> chunks = ReviewEngine.splitUtf8Safely(text, bytes);
        assertEquals(List.of(text), chunks);
    }

    @Test
    void splitUtf8Safely_progressesWhenSingleCharExceedsLimit() {
        String text = "你😀";
        List<String> chunks = ReviewEngine.splitUtf8Safely(text, 2);
        assertEquals(List.of("你", "😀"), chunks);
    }
}
