package com.example.mcai.handler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 命令安全判定器 —— 纯逻辑实现，不依赖任何 Minecraft 类，便于单元测试。
 *
 * <p>职责：
 * <ul>
 *   <li>命令归一化（去除首尾空白与多余的 '/'）</li>
 *   <li>Mod 内部命令禁用列表</li>
 *   <li>严格模式白名单判定（命令根 + 一层子命令，<b>精确匹配</b>，不做字符串前缀匹配）</li>
 *   <li>审批判定 {@link #needsApproval(String)}</li>
 * </ul>
 *
 * <p>安全语义（严格模式）：
 * <ol>
 *   <li>空命令一律进入审批（绝不自动执行）；</li>
 *   <li>{@code requireApprovalCommands} 中的根命令一律进入审批，优先级高于白名单；</li>
 *   <li>白名单规则精确匹配：单 token 规则匹配命令根；双 token 规则匹配「根 + 第一个参数」；</li>
 *   <li>其余命令一律进入审批。</li>
 * </ol>
 *
 * <p>由于采用分词后的精确匹配，{@code data get} 规则<em>不会</em>放行
 * {@code data getevil} / {@code data merge} 之类的命令，修复了旧实现中
 * {@code command.startsWith(safe)} 造成的前缀绕过漏洞。
 */
public final class CommandSafetyChecker {

    private static final Logger LOGGER = LoggerFactory.getLogger("MCAI-CommandSafety");

    /**
     * 禁止 AI 执行的 Mod 内部命令（命令根）。
     *
     * <p>必须覆盖 {@code CommandRegistry} / {@code ReviewCommandRegistry} 注册的<b>全部</b>
     * Mod 命令，否则 AI 可以通过 {@code execute_minecraft_command} 直接触发
     * {@code /aikill}、{@code /aireload}、{@code /airesetprompts} 等危险运维命令。
     * 其中 {@code aiwiki} / {@code aicheck} 为历史遗留名称，保留以防旧配置或别名声效。
     */
    public static final Set<String> FORBIDDEN_ROOTS = Set.of(
            "ai", "aikb", "aiwiki", "aiquery", "aiaccept", "aireject", "aicancel",
            "aireload", "airesetprompts", "aitest", "aicheck", "aiscore",
            "aikill", "aicontrol", "aidebug", "aipersona", "aireview");

    /**
     * 严格模式默认白名单：仅无副作用的只读命令。
     * 已移除 say / title / tell / msg / w / scoreboard / fetchprofile（它们会发送消息、
     * 展示标题或修改计分板，均属有副作用的操作，必须走审批）。
     */
    public static final List<String> DEFAULT_SAFE_COMMANDS = List.of(
            "help", "list", "seed", "locate", "version", "data get");

    /** 白名单规则允许的最大层级（根 + 一层子命令） */
    public static final int MAX_RULE_DEPTH = 2;

    /** 规则中允许出现的字符：小写字母、数字、下划线、连字符 */
    private static final Pattern VALID_TOKEN = Pattern.compile("[a-z0-9_\\-]+");

    private final boolean strictMode;
    private final Set<String> requireApprovalRoots;
    private final Set<String> safeRoots = new HashSet<>();
    private final Map<String, Set<String>> safeSubCommands = new HashMap<>();

    public CommandSafetyChecker(boolean strictMode,
                                Collection<String> requireApprovalCommands,
                                Collection<String> safeCommands) {
        this.strictMode = strictMode;
        this.requireApprovalRoots = toRootSet(requireApprovalCommands);
        parseSafeCommands(safeCommands);
    }

    // ═══════════════════════════════════════════════════════════════
    // 归一化 / 分词
    // ═══════════════════════════════════════════════════════════════

    /** 移除命令开头多余的 '/' 与首尾空白，兼容 AI 多带斜杠的情况。 */
    public static String normalize(String command) {
        if (command == null) return "";
        String trimmed = command.trim();
        while (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        return trimmed;
    }

    /** 按空白分词并统一转小写；空命令返回空列表。 */
    public static List<String> tokens(String command) {
        String normalized = normalize(command);
        if (normalized.isEmpty()) return List.of();
        String[] parts = normalized.split("\\s+");
        List<String> out = new java.util.ArrayList<>(parts.length);
        for (String p : parts) {
            if (!p.isEmpty()) out.add(p.toLowerCase(Locale.ROOT));
        }
        return out;
    }

    /** 提取命令根（第一个 token），空命令返回空字符串。 */
    public static String rootOf(String command) {
        List<String> t = tokens(command);
        return t.isEmpty() ? "" : t.get(0);
    }

    // ═══════════════════════════════════════════════════════════════
    // 判定
    // ═══════════════════════════════════════════════════════════════

    /** 是否为 Mod 内部命令（禁止 AI 调用，直接拒绝而非审批）。 */
    public boolean isForbidden(String command) {
        String root = rootOf(command);
        return !root.isEmpty() && FORBIDDEN_ROOTS.contains(root);
    }

    /**
     * 是否需要管理员审批。
     *
     * @return true = 必须审批；false = 严格模式下命中只读白名单，可直接执行
     */
    public boolean needsApproval(String command) {
        List<String> t = tokens(command);
        if (t.isEmpty()) {
            // 空命令绝不自动放行
            return true;
        }
        String root = t.get(0);

        // 1) 显式审批名单优先级最高（即使同时在白名单内也要审批）
        if (requireApprovalRoots.contains(root)) return true;

        if (!strictMode) return false;

        // 2) 单 token 规则：精确匹配命令根
        if (safeRoots.contains(root)) return false;

        // 3) 双 token 规则：精确匹配「根 + 第一个参数」
        Set<String> subs = safeSubCommands.get(root);
        if (subs != null && t.size() >= 2 && subs.contains(t.get(1))) return false;

        // 4) 其余一律审批
        return true;
    }

    /** 当前是否启用严格模式。 */
    public boolean isStrictMode() { return strictMode; }

    /** 供测试与诊断：解析后的单 token 安全根命令。 */
    public Set<String> getSafeRoots() { return Set.copyOf(safeRoots); }

    /** 供测试与诊断：解析后的「根 → 允许的子命令」映射。 */
    public Map<String, Set<String>> getSafeSubCommands() {
        Map<String, Set<String>> copy = new HashMap<>();
        safeSubCommands.forEach((k, v) -> copy.put(k, Set.copyOf(v)));
        return copy;
    }

    // ═══════════════════════════════════════════════════════════════
    // 解析 / 校验
    // ═══════════════════════════════════════════════════════════════

    /**
     * 校验一条白名单规则是否符合格式：
     * 1-2 个 token，每个 token 仅含小写字母/数字/下划线/连字符。
     * 管理员通过配置扩展白名单时会先经过此校验，非法规则一律丢弃，避免意外放宽权限。
     */
    public static boolean isValidRule(String rule) {
        if (rule == null) return false;
        String trimmed = rule.trim();
        if (trimmed.isEmpty()) return false;
        String[] parts = trimmed.split("\\s+");
        if (parts.length > MAX_RULE_DEPTH) return false;
        for (String p : parts) {
            if (!VALID_TOKEN.matcher(p.toLowerCase(Locale.ROOT)).matches()) return false;
        }
        return true;
    }

    private void parseSafeCommands(Collection<String> rules) {
        if (rules == null) return;
        for (String raw : rules) {
            if (raw == null) continue;
            String rule = raw.trim().toLowerCase(Locale.ROOT);
            if (rule.isEmpty()) continue;
            if (!isValidRule(rule)) {
                LOGGER.warn("[安全] 忽略非法的严格模式白名单规则: '{}'（仅允许 1-2 个 token，字符限 a-z 0-9 _ -）", raw);
                continue;
            }
            String[] parts = rule.split("\\s+");
            if (parts.length == 1) {
                safeRoots.add(parts[0]);
            } else {
                safeSubCommands.computeIfAbsent(parts[0], k -> new HashSet<>()).add(parts[1]);
            }
        }
    }

    private static Set<String> toRootSet(Collection<String> commands) {
        Set<String> out = new HashSet<>();
        if (commands == null) return out;
        for (String c : commands) {
            if (c == null) continue;
            String root = rootOf(c);
            if (!root.isEmpty()) out.add(root);
        }
        return out;
    }
}
