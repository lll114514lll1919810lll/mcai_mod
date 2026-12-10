package com.example.mcai.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 语言文件（zh_cn.json / en_us.json）一致性与占位符守卫测试。
 */
class LangFileConsistencyTest {

    private static final Path LANG_DIR = Path.of("src", "main", "resources", "assets", "mcai", "lang");
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("%(?:\\d+\\$)?[a-zA-Z%]");

    @Test
    void zhAndEnLangFiles_haveIdenticalKeysAndPlaceholders() throws IOException {
        JsonObject zh = readLang("zh_cn.json");
        JsonObject en = readLang("en_us.json");

        Set<String> zhKeys = new LinkedHashSet<>(zh.keySet());
        Set<String> enKeys = new LinkedHashSet<>(en.keySet());

        Set<String> missingInEn = new LinkedHashSet<>(zhKeys);
        missingInEn.removeAll(enKeys);
        Set<String> missingInZh = new LinkedHashSet<>(enKeys);
        missingInZh.removeAll(zhKeys);

        assertTrue(missingInEn.isEmpty(), "en_us.json 缺少键: " + missingInEn);
        assertTrue(missingInZh.isEmpty(), "zh_cn.json 缺少键: " + missingInZh);

        for (String key : zhKeys) {
            String zhVal = zh.get(key).getAsString();
            String enVal = en.get(key).getAsString();
            assertEquals(extractPlaceholders(zhVal), extractPlaceholders(enVal),
                    "占位符不一致，key=" + key);
        }
    }

    @Test
    void langFiles_excludeRemovedDeadKeys() throws IOException {
        JsonObject zh = readLang("zh_cn.json");
        JsonObject en = readLang("en_us.json");
        assertFalse(zh.has("mcai.cmd.exec.broadcast_approval_instructions"));
        assertFalse(en.has("mcai.cmd.exec.broadcast_approval_instructions"));
    }

    private static JsonObject readLang(String fileName) throws IOException {
        Path file = LANG_DIR.resolve(fileName);
        assertTrue(Files.exists(file), "语言文件不存在: " + file.toAbsolutePath());
        String raw = Files.readString(file, StandardCharsets.UTF_8);
        JsonElement el = JsonParser.parseString(raw);
        assertTrue(el.isJsonObject(), "语言文件根元素必须是 JSON 对象: " + fileName);
        JsonObject obj = el.getAsJsonObject();
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            assertTrue(entry.getValue().isJsonPrimitive() && entry.getValue().getAsJsonPrimitive().isString(),
                    "语言键值必须是字符串: " + entry.getKey());
        }
        return obj;
    }

    private static List<String> extractPlaceholders(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = PLACEHOLDER_PATTERN.matcher(text);
        while (m.find()) {
            String token = m.group();
            if (!"%%".equals(token)) {
                out.add(token);
            }
        }
        return out;
    }
}
