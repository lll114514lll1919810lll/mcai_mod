package com.example.mcai.config;

import com.example.mcai.handler.CommandExecutionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 配置语义与审批一致性测试（P0）。
 *
 * <p>使用 {@link ModConfig#load(Path)} 直接走「读取 JSON → validate()」的真实加载路径，
 * 不依赖 FabricLoader，因此可以在普通 JUnit 环境下验证：
 * <ul>
 *   <li>{@code aiMaxConcurrent=0} 加载后仍然为 0（0 = 不限制）；</li>
 *   <li>审批超时确实来自配置项，且命令与命令链共用同一取值；</li>
 *   <li>严格模式白名单的默认值与格式校验。</li>
 * </ul>
 */
class ModConfigApprovalTest {

    @TempDir
    Path tempDir;

    private ModConfig loadJson(String json) throws IOException {
        Path p = tempDir.resolve("config.json");
        Files.writeString(p, json);
        return ModConfig.load(p);
    }

    // ═══════════════════════════════════════════════════════════════
    // aiMaxConcurrent = 0（不限制）
    // ═══════════════════════════════════════════════════════════════

    @Test
    void aiMaxConcurrent_zeroIsPreservedAfterLoad() throws IOException {
        ModConfig cfg = loadJson("{\"aiMaxConcurrent\":0}");
        assertEquals(0, cfg.getAiMaxConcurrent(), "0 表示不限制，加载后必须仍为 0");
    }

    @Test
    void aiMaxConcurrent_defaultIsThree() {
        assertEquals(3, new ModConfig().getAiMaxConcurrent());
    }

    @Test
    void aiMaxConcurrent_positiveIsPreserved() throws IOException {
        assertEquals(5, loadJson("{\"aiMaxConcurrent\":5}").getAiMaxConcurrent());
    }

    @Test
    void aiMaxConcurrent_negativeFallsBackToZero() throws IOException {
        assertEquals(0, loadJson("{\"aiMaxConcurrent\":-1}").getAiMaxConcurrent(),
                "负数应视为 0（不限制）而不是被夹到 1");
    }

    @Test
    void aiMaxConcurrent_absurdValueIsCapped() throws IOException {
        assertEquals(1000, loadJson("{\"aiMaxConcurrent\":100000}").getAiMaxConcurrent());
    }

    @Test
    void aiMaxConcurrent_zeroSurvivesRoundTrip() throws IOException {
        // 先加载 0，保存后再加载，仍然要为 0
        Path p = tempDir.resolve("config.json");
        Files.writeString(p, "{\"aiMaxConcurrent\":0}");
        ModConfig first = ModConfig.load(p);
        assertEquals(0, first.getAiMaxConcurrent());
        // 再次加载同一个文件（模拟热重载）语义不变
        assertEquals(0, ModConfig.load(p).getAiMaxConcurrent());
    }

    // ═══════════════════════════════════════════════════════════════
    // 审批超时
    // ═══════════════════════════════════════════════════════════════

    @Test
    void approvalTimeout_defaultIsTenMinutes() {
        assertEquals(10, new ModConfig().getApprovalTimeoutMinutes());
    }

    @Test
    void approvalTimeout_isReadFromConfig() throws IOException {
        assertEquals(7, loadJson("{\"approvalTimeoutMinutes\":7}").getApprovalTimeoutMinutes());
        assertEquals(25, loadJson("{\"approvalTimeoutMinutes\":25}").getApprovalTimeoutMinutes());
    }

    @Test
    void approvalTimeout_isClampedToValidRange() throws IOException {
        assertEquals(1, loadJson("{\"approvalTimeoutMinutes\":0}").getApprovalTimeoutMinutes());
        assertEquals(1, loadJson("{\"approvalTimeoutMinutes\":-5}").getApprovalTimeoutMinutes());
        assertEquals(60, loadJson("{\"approvalTimeoutMinutes\":9999}").getApprovalTimeoutMinutes());
    }

    @Test
    void approvalTimeout_sharedByCommandAndChainPaths() {
        // 单命令与命令链都经由同一个取数方法，因此二者必然一致
        ModConfig cfg = new ModConfig();
        cfg.setApprovalTimeoutMinutes(4);
        assertEquals(4, CommandExecutionService.approvalTimeoutMinutes(cfg));
        cfg.setApprovalTimeoutMinutes(17);
        assertEquals(17, CommandExecutionService.approvalTimeoutMinutes(cfg));
    }

    @Test
    void approvalTimeout_configChangeIsVisibleImmediately() throws IOException {
        ModConfig cfg = loadJson("{\"approvalTimeoutMinutes\":3}");
        assertEquals(3, CommandExecutionService.approvalTimeoutMinutes(cfg));
        // 模拟热重载后的新配置对象
        ModConfig reloaded = loadJson("{\"approvalTimeoutMinutes\":9}");
        assertEquals(9, CommandExecutionService.approvalTimeoutMinutes(reloaded));
    }

    // ═══════════════════════════════════════════════════════════════
    // 严格模式白名单默认值与格式校验
    // ═══════════════════════════════════════════════════════════════

    @Test
    void defaultSafeCommands_containOnlyReadOnlyCommands() {
        List<String> safe = new ModConfig().getSafeCommands();
        assertEquals(List.of("help", "list", "seed", "locate", "version", "data get"), safe);
    }

    @Test
    void defaultSafeCommands_excludeSideEffectCommands() {
        List<String> safe = new ModConfig().getSafeCommands();
        for (String banned : List.of("say", "title", "tell", "msg", "w", "scoreboard", "fetchprofile")) {
            assertFalse(safe.contains(banned), banned + " 必须从默认白名单中移除");
        }
    }

    @Test
    void absentSafeCommands_usesDefaults() throws IOException {
        ModConfig cfg = loadJson("{\"apiKey\":\"x\"}");
        assertEquals(new ModConfig().getSafeCommands(), cfg.getSafeCommands());
    }

    @Test
    void emptySafeCommands_usesDefaults() throws IOException {
        ModConfig cfg = loadJson("{\"safeCommands\":[]}");
        assertEquals(new ModConfig().getSafeCommands(), cfg.getSafeCommands());
    }

    @Test
    void invalidSafeCommands_areDroppedOnLoad() throws IOException {
        ModConfig cfg = loadJson("""
                {"safeCommands":["help","time set","give @a diamond","!!","time set day","a b c","say {}"]}
                """);

        assertTrue(cfg.getSafeCommands().contains("help"), "合法规则应保留");
        assertTrue(cfg.getSafeCommands().contains("time set"), "合法的二级规则应保留");
        assertFalse(cfg.getSafeCommands().contains("give @a diamond"), "三段式规则应被丢弃");
        assertFalse(cfg.getSafeCommands().contains("time set day"), "三段式规则应被丢弃");
        assertFalse(cfg.getSafeCommands().contains("!!"), "非法字符规则应被丢弃");
        assertFalse(cfg.getSafeCommands().contains("a b c"), "超过两级的规则应被丢弃");
        assertFalse(cfg.getSafeCommands().contains("say {}"), "含非法字符的规则应被丢弃");
    }

    @Test
    void allInvalidSafeCommands_fallBackToDefaults() throws IOException {
        ModConfig cfg = loadJson("{\"safeCommands\":[\"give @a diamond\",\"!!\"]}");
        assertEquals(new ModConfig().getSafeCommands(), cfg.getSafeCommands(),
                "全部非法时应回退到内置默认白名单");
    }

    @Test
    void duplicateSafeCommands_areDeduplicated() throws IOException {
        ModConfig cfg = loadJson("{\"safeCommands\":[\"help\",\"HELP\",\"help\"]}");
        assertEquals(1, cfg.getSafeCommands().size(), "重复规则应被去重");
    }

    @Test
    void safeCommands_areTrimmedAndLowercased() throws IOException {
        ModConfig cfg = loadJson("{\"safeCommands\":[\"  HELP  \",\"Locate\"]}");
        assertTrue(cfg.getSafeCommands().contains("help"));
        assertTrue(cfg.getSafeCommands().contains("locate"));
    }
}
