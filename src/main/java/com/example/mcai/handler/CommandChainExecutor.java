package com.example.mcai.handler;

import com.example.mcai.MCAIMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 命令链执行器 —— 负责单命令与命令链在服务端线程上的调度、执行上下文选择与结果汇总。
 *
 * <p>真正的命令执行通过 {@link CommandRunner} 回调交给
 * {@link CommandExecutionService}（它持有 {@code executeAsOp} 的 Minecraft 命令源构造逻辑），
 * 本类只关心「何时执行、用谁的上下文、如何汇总结果」。
 */
public class CommandChainExecutor {

    /** 命令链两条命令之间允许的最大间隔（秒） */
    public static final int MAX_CHAIN_INTERVAL = 10;

    /** 执行一条已归一化命令的回调：返回命令输出（或失败描述）。 */
    @FunctionalInterface
    public interface CommandRunner {
        String run(String normalizedCommand, MinecraftServer server, ServerPlayer contextPlayer);
    }

    private final MCAIMod mod;
    private final CommandRunner runner;

    public CommandChainExecutor(MCAIMod mod, CommandRunner runner) {
        this.mod = mod;
        this.runner = runner;
    }

    /**
     * 直接在调用线程上顺序执行命令链（无需审批的场景）。
     *
     * @return 供 AI 阅读的执行汇总
     */
    public String executeDirect(List<String> commands, int intervalSeconds,
                                ServerPlayer player, MinecraftServer server) {
        String displayName = player != null ? player.getScoreboardName() : "console";
        StringBuilder summary = new StringBuilder();
        summary.append("命令链执行完毕 (").append(commands.size()).append(" 条):\n");
        int success = 0, failed = 0;

        for (int i = 0; i < commands.size(); i++) {
            if (i > 0 && intervalSeconds > 0) {
                try {
                    Thread.sleep(intervalSeconds * 1000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            String cmd = commands.get(i);
            String result = runOnServerThread(cmd, player, displayName, server);
            appendResult(summary, i, cmd, result);
            if (isFailure(result)) failed++; else success++;
        }

        summary.append("成功: ").append(success).append(" 失败: ").append(failed);
        return summary.toString();
    }

    /**
     * 在独立线程上执行已获批准的命令链，完成后写入 {@code chain.future}。
     * 线程可被 {@link CommandApprovalManager#interruptChain} 中断（玩家取消 / 断线）。
     */
    public void executeApprovedChain(CommandExecutionService.PendingChain chain,
                                     ServerPlayer requester, MinecraftServer server) {
        executeApprovedChain(chain, requester, server, null);
    }

    /**
     * 在独立线程上执行已获批准的命令链，并在结束时触发 {@code onComplete} 清理回调。
     */
    public void executeApprovedChain(CommandExecutionService.PendingChain chain,
                                     ServerPlayer requester, MinecraftServer server,
                                     Runnable onComplete) {
        Thread execThread = new Thread(() -> {
            try {
                StringBuilder summary = new StringBuilder();
                summary.append("命令链 #").append(chain.id).append(" 执行完毕 (").append(chain.commands.size()).append(" 条):\n");
                int success = 0, failed = 0;

                for (int i = 0; i < chain.commands.size(); i++) {
                    if (Thread.currentThread().isInterrupted()) {
                        summary.append("  [执行被中断]\n");
                        break;
                    }
                    if (i > 0 && chain.intervalSeconds > 0) {
                        try {
                            Thread.sleep(chain.intervalSeconds * 1000L);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            summary.append("  [执行被中断]\n");
                            break;
                        }
                    }
                    String cmd = chain.commands.get(i);
                    String result = runOnServerThread(cmd, requester, chain.requesterName, server);
                    appendResult(summary, i, cmd, result);
                    if (isFailure(result)) failed++; else success++;
                }

                summary.append("成功: ").append(success).append(" 失败: ").append(failed);
                CommandApprovalManager.completeQuietly(chain.future, summary.toString());
            } finally {
                chain.executing = false;
                chain.executionThread = null;
                if (onComplete != null) {
                    onComplete.run();
                }
            }
        }, "MCAI-Chain-" + chain.id);
        execThread.setDaemon(true);
        chain.executionThread = execThread;
        chain.executing = true;
        execThread.start();
    }

    /**
     * 把一条命令投递到服务端线程执行并等待结果，同时广播执行回执、写入聊天日志。
     */
    public String runOnServerThread(String command, ServerPlayer contextPlayer,
                                    String displayName, MinecraftServer server) {
        CompletableFuture<String> future = new CompletableFuture<>();
        server.execute(() -> {
            try {
                String result = runner.run(command, server, contextPlayer);
                server.getPlayerList().broadcastSystemMessage(
                        Component.translatable("mcai.cmd.exec.broadcast_direct", displayName, command,
                                result.isEmpty() ? "" : result),
                        false
                );
                mod.getChatLog().add("AI → " + displayName, "/" + command
                        + (result.isEmpty() || "Command executed".equals(result) ? "" : " (" + result + ")"));
                future.complete(result.isEmpty() ? "Command executed" : result);
            } catch (Exception e) {
                future.complete("Execution failed: " + e.getMessage());
            }
        });
        try {
            return future.get(mod.getConfig().getCommandExecTimeoutSeconds(), TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            return "Execution timeout";
        } catch (Exception e) {
            return "Execution error: " + e.getMessage();
        }
    }

    private void appendResult(StringBuilder summary, int index, String cmd, String result) {
        summary.append("  ").append(index + 1).append(". /").append(cmd).append(" → ").append(result).append("\n");
    }

    /** 与旧实现保持一致的失败判定。 */
    private static boolean isFailure(String result) {
        return result.contains("failed") || result.contains("error") || result.contains("Syntax")
                || result.contains("timeout");
    }
}
