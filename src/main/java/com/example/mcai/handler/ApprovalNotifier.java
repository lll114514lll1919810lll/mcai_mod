package com.example.mcai.handler;

import com.example.mcai.MCAIMod;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 审批通知器 —— 负责把待审批命令 / 命令链广播给管理员，并附上可点击的
 * [批准] / [拒绝] / [取消] 组件。
 *
 * <p>从 {@link CommandExecutionService} 中拆出，使广播与 UI 组装逻辑独立于审批状态管理。
 */
public class ApprovalNotifier {

    // ── 审批按钮主题色（ARGB） ──
    private static final int COLOR_APPROVE = 0x55FF55;
    private static final int COLOR_REJECT = 0xFF5555;
    private static final int COLOR_CANCEL = 0xAAAAAA;
    private static final int COLOR_HINT = 0x888888;

    private final MCAIMod mod;

    public ApprovalNotifier(MCAIMod mod) {
        this.mod = mod;
    }

    /** 广播单条待审批命令，并给请求者与管理员发送可点击组件。 */
    public void notifyPendingCommand(CommandExecutionService.PendingCommand pending,
                                     MinecraftServer server, int timeoutMinutes) {
        server.execute(() -> {
            server.getPlayerList().broadcastSystemMessage(
                    Component.translatable("mcai.cmd.exec.broadcast_approval_request", pending.requesterName, pending.command),
                    false
            );
            mod.getChatLog().add("系统", pending.requesterName + " 请求 /" + pending.command + " (审批中 #" + pending.id + ")");

            // 给请求者发送可点击的取消提示
            ServerPlayer requester = server.getPlayerList().getPlayer(pending.requesterId);
            if (requester != null) {
                Component cancelHint = Component.translatable("mcai.cmd.exec.cancel_hint",
                                String.valueOf(pending.id), String.valueOf(pending.id))
                        .withStyle(style -> style
                                .withColor(TextColor.fromRgb(COLOR_CANCEL))
                                .withClickEvent(new ClickEvent.RunCommand("/aicancel " + pending.id))
                                .withHoverEvent(new HoverEvent.ShowText(Component.translatable("mcai.cmd.hover.cancel_command")))
                        );
                requester.sendSystemMessage(cancelHint);
            }

            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (CommandExecutionService.isAdmin(p, server)) {
                    p.sendSystemMessage(Component.empty()
                            .append(approveButton("/aiaccept " + pending.id, "mcai.cmd.hover.approve_command"))
                            .append(Component.literal(" "))
                            .append(rejectButton("/aireject " + pending.id, "mcai.cmd.hover.reject_command"))
                            .append(Component.literal(" "))
                            .append(cancelButton("/aicancel " + pending.id, "mcai.cmd.hover.cancel_command"))
                            .append(timeoutHint(timeoutMinutes)));
                }
            }
        });
    }

    /** 广播待审批命令链，并给请求者与管理员发送可点击组件。 */
    public void notifyPendingChain(CommandExecutionService.PendingChain chain,
                                   MinecraftServer server, int timeoutMinutes) {
        server.execute(() -> {
            // 组装命令链展示文本（全部走 i18n）
            Component requestMsg = Component.translatable("mcai.cmd.chain.request", chain.requesterName, String.valueOf(chain.id));
            Component infoMsg = Component.translatable("mcai.cmd.chain.request_info", chain.commands.size());

            StringBuilder fullMsg = new StringBuilder();
            fullMsg.append(requestMsg.getString()).append(infoMsg.getString());
            if (chain.intervalSeconds > 0) {
                fullMsg.append(Component.translatable("mcai.cmd.chain.request_interval", chain.intervalSeconds).getString());
            }
            fullMsg.append(Component.translatable("mcai.cmd.chain.request_close").getString()).append("\n");
            for (int i = 0; i < chain.commands.size(); i++) {
                fullMsg.append(Component.translatable("mcai.cmd.chain.command_item", i + 1, chain.commands.get(i)).getString()).append("\n");
            }

            server.getPlayerList().broadcastSystemMessage(Component.literal(fullMsg.toString().trim()), false);
            mod.getChatLog().add("系统", chain.requesterName + " 请求命令链 #" + chain.id + " (" + chain.commands.size() + "条命令) (审批中)");

            // 给请求者发送可点击的取消提示
            ServerPlayer requester = server.getPlayerList().getPlayer(chain.requesterId);
            if (requester != null) {
                Component cancelHint = Component.translatable("mcai.cmd.exec.cancel_hint",
                                String.valueOf(chain.id), String.valueOf(chain.id))
                        .withStyle(style -> style
                                .withColor(TextColor.fromRgb(COLOR_CANCEL))
                                .withClickEvent(new ClickEvent.RunCommand("/aicancel " + chain.id))
                                .withHoverEvent(new HoverEvent.ShowText(Component.translatable("mcai.cmd.hover.cancel_chain")))
                        );
                requester.sendSystemMessage(cancelHint);
            }

            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (CommandExecutionService.isAdmin(p, server)) {
                    p.sendSystemMessage(Component.empty()
                            .append(approveButton("/aiaccept " + chain.id, "mcai.cmd.hover.approve_chain"))
                            .append(Component.literal(" "))
                            .append(rejectButton("/aireject " + chain.id, "mcai.cmd.hover.reject_chain"))
                            .append(Component.literal(" "))
                            .append(cancelButton("/aicancel " + chain.id, "mcai.cmd.hover.cancel_chain"))
                            .append(timeoutHint(timeoutMinutes)));
                }
            }
        });
    }

    // ── 组件工厂 ──

    private Component approveButton(String runCommand, String hoverKey) {
        return Component.translatable("mcai.cmd.button.approve")
                .withStyle(style -> style
                        .withColor(TextColor.fromRgb(COLOR_APPROVE))
                        .withClickEvent(new ClickEvent.RunCommand(runCommand))
                        .withHoverEvent(new HoverEvent.ShowText(Component.translatable(hoverKey)))
                );
    }

    private Component rejectButton(String runCommand, String hoverKey) {
        return Component.translatable("mcai.cmd.button.reject")
                .withStyle(style -> style
                        .withColor(TextColor.fromRgb(COLOR_REJECT))
                        .withClickEvent(new ClickEvent.RunCommand(runCommand))
                        .withHoverEvent(new HoverEvent.ShowText(Component.translatable(hoverKey)))
                );
    }

    private Component cancelButton(String runCommand, String hoverKey) {
        return Component.translatable("mcai.cmd.button.cancel")
                .withStyle(style -> style
                        .withColor(TextColor.fromRgb(COLOR_CANCEL))
                        .withClickEvent(new ClickEvent.RunCommand(runCommand))
                        .withHoverEvent(new HoverEvent.ShowText(Component.translatable(hoverKey)))
                );
    }

    /** 超时提示，分钟数来自配置，保证界面与真实审批超时一致。 */
    private Component timeoutHint(int timeoutMinutes) {
        return Component.translatable("mcai.cmd.hover.timeout", String.valueOf(timeoutMinutes))
                .withStyle(style -> style.withColor(TextColor.fromRgb(COLOR_HINT)));
    }
}
