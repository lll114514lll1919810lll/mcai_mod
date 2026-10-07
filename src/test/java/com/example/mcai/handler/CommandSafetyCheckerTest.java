package com.example.mcai.handler;

import com.example.mcai.config.ModConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 命令安全规则测试（P0）。
 *
 * <p>覆盖验收标准：严格模式下任何「修改状态 / 发送消息 / 展示标题 / 改变计分板」的命令
 * 都必须进入审批；只读命令可直接执行；并验证空命令、斜杠归一化、大小写与前缀绕过。
 */
class CommandSafetyCheckerTest {

    private static CommandSafetyChecker strict() {
        return strict(ModConfig.DEFAULT_SAFE_COMMANDS);
    }

    private static CommandSafetyChecker strict(List<String> safeCommands) {
        return new CommandSafetyChecker(true,
                ModConfig.DEFAULT_REQUIRE_APPROVAL_COMMANDS, safeCommands);
    }

    private static CommandSafetyChecker nonStrict() {
        return new CommandSafetyChecker(false,
                ModConfig.DEFAULT_REQUIRE_APPROVAL_COMMANDS, ModConfig.DEFAULT_SAFE_COMMANDS);
    }

    // ═══════════════════════════════════════════════════════════════
    // 默认白名单：只读命令可直接执行
    // ═══════════════════════════════════════════════════════════════

    @Test
    void readOnlyCommands_doNotRequireApproval() {
        CommandSafetyChecker c = strict();
        assertFalse(c.needsApproval("help"), "help 应免审批");
        assertFalse(c.needsApproval("list"), "list 应免审批");
        assertFalse(c.needsApproval("seed"), "seed 应免审批");
        assertFalse(c.needsApproval("locate"), "locate 应免审批");
        assertFalse(c.needsApproval("version"), "version 应免审批");
    }

    @Test
    void locateWithArguments_doesNotRequireApproval() {
        CommandSafetyChecker c = strict();
        assertFalse(c.needsApproval("locate structure village"));
        assertFalse(c.needsApproval("locate biome desert"));
        assertFalse(c.needsApproval("locate poi minecraft:armorer"));
    }

    @Test
    void helpWithArguments_doesNotRequireApproval() {
        assertFalse(strict().needsApproval("help give"));
    }

    // ═══════════════════════════════════════════════════════════════
    // data get：显式二级命令规则
    // ═══════════════════════════════════════════════════════════════

    @Test
    void dataGet_isAllowed() {
        CommandSafetyChecker c = strict();
        assertFalse(c.needsApproval("data get entity @s Pos"));
        assertFalse(c.needsApproval("data get block 0 64 0 Items"));
        assertFalse(c.needsApproval("data get storage minecraft:foo bar"));
    }

    @Test
    void otherDataSubcommands_requireApproval() {
        CommandSafetyChecker c = strict();
        assertTrue(c.needsApproval("data merge entity @s {a:1}"), "data merge 必须审批");
        assertTrue(c.needsApproval("data modify entity @s Pos set 0 0 0"), "data modify 必须审批");
        assertTrue(c.needsApproval("data remove entity @s foo"), "data remove 必须审批");
        assertTrue(c.needsApproval("data getevil"), "data getevil 不能被 data get 规则放行");
    }

    // ═══════════════════════════════════════════════════════════════
    // 有副作用的命令必须审批（旧白名单中的 say/title/tell/msg/w/scoreboard/fetchprofile）
    // ═══════════════════════════════════════════════════════════════

    @Test
    void say_requiresApproval() {
        assertTrue(strict().needsApproval("say hello"));
        assertTrue(strict().needsApproval("say @a 大家好啊"));
    }

    @Test
    void title_requiresApproval() {
        CommandSafetyChecker c = strict();
        assertTrue(c.needsApproval("title @a title {\"text\":\"hi\"}"));
        assertTrue(c.needsApproval("title @a subtitle {\"text\":\"hi\"}"));
        assertTrue(c.needsApproval("title @a actionbar hi"));
        assertTrue(c.needsApproval("title @a times 10 70 20"));
    }

    @Test
    void tellMsgAndW_requireApproval() {
        CommandSafetyChecker c = strict();
        assertTrue(c.needsApproval("tell Player hello"));
        assertTrue(c.needsApproval("msg Player hello"));
        assertTrue(c.needsApproval("w Player hello"));
    }

    @Test
    void scoreboard_requiresApproval() {
        CommandSafetyChecker c = strict();
        assertTrue(c.needsApproval("scoreboard objectives remove test"));
        assertTrue(c.needsApproval("scoreboard objectives add test dummy"));
        assertTrue(c.needsApproval("scoreboard players set Player 1"));
        assertTrue(c.needsApproval("scoreboard objectives list"));
    }

    @Test
    void fetchprofile_requiresApproval() {
        assertTrue(strict().needsApproval("fetchprofile Player"));
    }

    @Test
    void stateChangingCommands_requireApproval() {
        CommandSafetyChecker c = strict();
        assertTrue(c.needsApproval("give @a diamond"));
        assertTrue(c.needsApproval("tp Player 0 0 0"));
        assertTrue(c.needsApproval("setblock 0 0 0 stone"));
        assertTrue(c.needsApproval("gamerule keepInventory true"));
        assertTrue(c.needsApproval("weather clear"));
        assertTrue(c.needsApproval("time set day"));
        assertTrue(c.needsApproval("effect give @a speed 10"));
        assertTrue(c.needsApproval("kill @e"));
        assertTrue(c.needsApproval("summon zombie"));
    }

    // ═══════════════════════════════════════════════════════════════
    // 空命令
    // ═══════════════════════════════════════════════════════════════

    @Test
    void emptyCommand_alwaysRequiresApproval() {
        CommandSafetyChecker c = strict();
        assertTrue(c.needsApproval(""), "空命令绝不能自动执行");
        assertTrue(c.needsApproval("   "), "纯空白命令绝不能自动执行");
        assertTrue(c.needsApproval(null), "null 命令绝不能自动执行");
        assertTrue(c.needsApproval("/"), "只有斜杠的命令绝不能自动执行");
        assertTrue(c.needsApproval("///   "), "多个斜杠 + 空白绝不能自动执行");
    }

    // ═══════════════════════════════════════════════════════════════
    // 斜杠归一化
    // ═══════════════════════════════════════════════════════════════

    @Test
    void slashNormalization() {
        assertEquals("give @a diamond", CommandSafetyChecker.normalize("/give @a diamond"));
        assertEquals("give @a diamond", CommandSafetyChecker.normalize("///give @a diamond"));
        assertEquals("give @a diamond", CommandSafetyChecker.normalize("  /give @a diamond  "));
        assertEquals("", CommandSafetyChecker.normalize(null));
        assertEquals("", CommandSafetyChecker.normalize(""));
        assertEquals("", CommandSafetyChecker.normalize("///"));
    }

    @Test
    void leadingSlashes_doNotBypassRules() {
        CommandSafetyChecker c = strict();
        assertFalse(c.needsApproval("/help"));
        assertFalse(c.needsApproval("//help"));
        assertFalse(c.needsApproval("  /locate biome desert  "));
        assertFalse(c.needsApproval("///data get entity @s Pos"));
        assertTrue(c.needsApproval("/say hi"), "带斜杠的 say 仍须审批");
        assertTrue(c.needsApproval("///scoreboard objectives remove test"));
        assertTrue(c.needsApproval("//data merge entity @s {a:1}"));
    }

    // ═══════════════════════════════════════════════════════════════
    // 大小写
    // ═══════════════════════════════════════════════════════════════

    @Test
    void matchingIsCaseInsensitive() {
        CommandSafetyChecker c = strict();
        assertFalse(c.needsApproval("HELP"));
        assertFalse(c.needsApproval("Locate Biome Desert"));
        assertFalse(c.needsApproval("DATA GET entity @s Pos"));
        assertTrue(c.needsApproval("SAY hi"), "大写 SAY 仍须审批");
        assertTrue(c.needsApproval("Title @a title x"));
        assertTrue(c.needsApproval("SCOREBOARD objectives remove test"));
        assertTrue(c.needsApproval("Data Merge entity @s {a:1}"));
    }

    // ═══════════════════════════════════════════════════════════════
    // 前缀绕过（旧实现 startsWith 的漏洞）
    // ═══════════════════════════════════════════════════════════════

    @Test
    void prefixBypassAttempts_requireApproval() {
        CommandSafetyChecker c = strict();
        // 旧实现用 command.startsWith("data get")，会错误放行这些命令
        assertTrue(c.needsApproval("data getevil"), "data getevil 不能被放行");
        assertTrue(c.needsApproval("data get_x"), "data get_x 不能被放行");
        // 单 token 规则旧实现用 equals(root)，这里确认新增的前缀混淆同样被拦
        assertTrue(c.needsApproval("helpme"));
        assertTrue(c.needsApproval("seeds"));
        assertTrue(c.needsApproval("listing"));
        assertTrue(c.needsApproval("locateXYZ"));
        assertTrue(c.needsApproval("versionx"));
    }

    @Test
    void multiTokenRule_doesNotMatchLongerPrefixes() {
        // 自定义规则 "time set" 不能放行 "time setday" 或 "time setx y"
        CommandSafetyChecker c = strict(List.of("time set"));
        assertFalse(c.needsApproval("time set day"));
        assertTrue(c.needsApproval("time setday"));
        assertTrue(c.needsApproval("time add 100"));
        assertTrue(c.needsApproval("weather clear"));
    }

    @Test
    void ruleDoesNotLeakToOtherRoots() {
        CommandSafetyChecker c = strict(List.of("data get"));
        assertTrue(c.needsApproval("entitydata get"), "根命令必须精确匹配");
        assertTrue(c.needsApproval("xdata get"));
    }

    // ═══════════════════════════════════════════════════════════════
    // 显式审批名单优先级 & 非严格模式
    // ═══════════════════════════════════════════════════════════════

    @Test
    void explicitApprovalList_winsOverWhitelist() {
        CommandSafetyChecker c = new CommandSafetyChecker(true, List.of("help"), List.of("help"));
        assertTrue(c.needsApproval("help"), "同时出现在审批名单与白名单时必须审批");
    }

    @Test
    void nonStrictMode_allowsUnlistedCommands() {
        CommandSafetyChecker c = nonStrict();
        assertFalse(c.needsApproval("give @a diamond"));
        assertFalse(c.needsApproval("say hi"));
        assertTrue(c.needsApproval("op Notch"), "显式审批名单在非严格模式下仍然生效");
        assertTrue(c.needsApproval("stop"));
        assertTrue(c.needsApproval(""), "空命令在非严格模式下也不放行");
    }

    // ═══════════════════════════════════════════════════════════════
    // Mod 内部命令禁用
    // ═══════════════════════════════════════════════════════════════

    @Test
    void modInternalCommands_areForbidden() {
        CommandSafetyChecker c = strict();
        // 必须覆盖 CommandRegistry / ReviewCommandRegistry 注册的所有 Mod 命令
        for (String root : List.of(
                "ai", "aikb", "aiquery", "aiaccept", "aireject", "aicancel",
                "aireload", "airesetprompts", "aitest", "aicheck", "aiscore",
                "aikill", "aicontrol", "aidebug", "aipersona", "aireview")) {
            assertTrue(c.isForbidden(root), root + " 必须被列为禁止命令");
            assertTrue(c.isForbidden(root + " somearg"), root + " 带参数时也必须被禁止");
        }
        assertTrue(c.isForbidden("ai hello"));
        assertTrue(c.isForbidden("/aikb test"));
        assertTrue(c.isForbidden("AIRELOAD"));
        assertTrue(c.isForbidden("aiaccept 3"));
        assertTrue(c.isForbidden("aicancel"));
        assertTrue(c.isForbidden("///aireview export"));
        // 这些不是 Mod 命令，不得误判
        assertFalse(c.isForbidden("help"));
        assertFalse(c.isForbidden("give @a diamond"));
        assertFalse(c.isForbidden(""));
        assertFalse(c.isForbidden(null));
    }

    // ═══════════════════════════════════════════════════════════════
    // 管理员扩展白名单 + 格式校验
    // ═══════════════════════════════════════════════════════════════

    @Test
    void adminCanExtendWhitelist() {
        CommandSafetyChecker c = strict(List.of("help", "time set", "weather"));
        assertFalse(c.needsApproval("time set day"));
        assertFalse(c.needsApproval("weather clear"));
        assertTrue(c.needsApproval("time add 100"), "只放行精确的二级子命令");
    }

    @Test
    void invalidWhitelistRules_areDropped() {
        List<String> rules = List.of(
                "help",              // 合法
                "time set",          // 合法（二级）
                "give @a diamond",   // 3 个 token → 非法
                "a b c",             // 3 个 token → 非法
                "say {}",            // 非法字符
                "!!",                // 非法字符
                "   "                // 空白
        );
        CommandSafetyChecker c = strict(rules);

        assertTrue(c.getSafeRoots().contains("help"));
        assertFalse(c.getSafeRoots().contains("time"), "二级规则不应进入单 token 白名单");
        assertTrue(c.getSafeSubCommands().containsKey("time"), "合法的二级规则应保留在子命令表中");
        assertEquals(Set.of("set"), c.getSafeSubCommands().get("time"));
        assertFalse(c.getSafeRoots().contains("give"), "含参数的三段式规则必须被丢弃");
        assertFalse(c.getSafeRoots().contains("say"), "含非法字符的规则必须被丢弃");
        assertFalse(c.getSafeRoots().contains("a"), "超过两级的规则必须被丢弃");
        // 非法规则不会放行任何命令
        assertTrue(c.needsApproval("give @a diamond"));
    }

    @Test
    void isValidRule_formatChecks() {
        assertTrue(CommandSafetyChecker.isValidRule("help"));
        assertTrue(CommandSafetyChecker.isValidRule("data get"));
        assertTrue(CommandSafetyChecker.isValidRule("ban-ip"));
        assertTrue(CommandSafetyChecker.isValidRule("save-all"));
        assertTrue(CommandSafetyChecker.isValidRule("  help  "), "首尾空白应被容忍");
        assertFalse(CommandSafetyChecker.isValidRule(null));
        assertFalse(CommandSafetyChecker.isValidRule(""));
        assertFalse(CommandSafetyChecker.isValidRule("   "));
        assertFalse(CommandSafetyChecker.isValidRule("give @a diamond"));
        assertFalse(CommandSafetyChecker.isValidRule("say hi there"));
        assertFalse(CommandSafetyChecker.isValidRule("help;rm -rf /"));
        assertFalse(CommandSafetyChecker.isValidRule("say *"));
    }

    // ═══════════════════════════════════════════════════════════════
    // 分词 / 取根
    // ═══════════════════════════════════════════════════════════════

    @Test
    void tokensAndRoot() {
        assertEquals(List.of("give", "@a", "diamond"), CommandSafetyChecker.tokens("/Give @a Diamond"));
        assertEquals(List.of(), CommandSafetyChecker.tokens("   "));
        assertEquals("locate", CommandSafetyChecker.rootOf("  /LOCATE biome desert "));
        assertEquals("", CommandSafetyChecker.rootOf(null));
    }

    @Test
    void defaultWhitelistExcludesSideEffectCommands() {
        // 白名单本身不应再包含这些有副作用的命令
        for (String banned : List.of("say", "title", "tell", "msg", "w", "scoreboard", "fetchprofile")) {
            assertFalse(ModConfig.DEFAULT_SAFE_COMMANDS.contains(banned),
                    banned + " 不应出现在默认白名单中");
        }
        for (String allowed : List.of("help", "list", "seed", "locate", "version", "data get")) {
            assertTrue(ModConfig.DEFAULT_SAFE_COMMANDS.contains(allowed),
                    allowed + " 应保留在默认白名单中");
        }
    }
}
