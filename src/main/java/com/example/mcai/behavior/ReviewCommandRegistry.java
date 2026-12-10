package com.example.mcai.behavior;
import com.example.mcai.handler.AdminCommandAccess;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.function.Supplier;
import java.util.function.ToIntBiFunction;
import java.util.concurrent.CompletableFuture;
public class ReviewCommandRegistry {
    private static final Logger LOGGER = LoggerFactory.getLogger("MCAI-ReviewCmd");
    private final ChatReviewSystem chatReviewSystem;
    private final AdminApprovalQueue approvalQueue;
    private final ReviewEngine reviewEngine;
    public ReviewCommandRegistry(ChatReviewSystem crs, AdminApprovalQueue aq, ReviewEngine re) {
        this.chatReviewSystem = crs; this.approvalQueue = aq; this.reviewEngine = re;
    }
    private CompletableFuture<Suggestions> approvalIds(SuggestionsBuilder builder) {
        for (int id : approvalQueue.getUnresolvedIds()) {
            var item = approvalQueue.getItem(id);
            if (item != null) builder.suggest(id, Component.translatable("mcai.review.suggest.item", item.targetPlayerName, item.reason));
            else builder.suggest(id);
        }
        return builder.buildFuture();
    }
    public static LiteralArgumentBuilder<CommandSourceStack> createAiReviewCommand(Supplier<ChatReviewSystem> reviewSystem) {
        var suggestions = AdminCommandAccess.adminSuggestions((server, ctx, builder) -> {
            var review = reviewSystem.get();
            return review == null ? Suggestions.empty() : review.getCommandRegistry().approvalIds(builder);
        });
        return AdminCommandAccess.literal("aireview")
                .then(Commands.literal("approve").then(Commands.argument("id", IntegerArgument.integer(1))
                        .suggests(suggestions).executes(withReview(reviewSystem, (registry, ctx) ->
                                registry.handleApproval(ctx.getSource(), IntegerArgument.getInteger(ctx, "id"), true)))))
                .then(Commands.literal("reject").then(Commands.argument("id", IntegerArgument.integer(1))
                        .suggests(suggestions).executes(withReview(reviewSystem, (registry, ctx) ->
                                registry.handleApproval(ctx.getSource(), IntegerArgument.getInteger(ctx, "id"), false)))))
                .then(Commands.literal("start").executes(withReview(reviewSystem, (registry, ctx) -> {
                    registry.chatReviewSystem.triggerManualReview(ctx.getSource().getPlayer());
                    ctx.getSource().sendSuccess(() -> Component.translatable("mcai.review.started"), false);
                    return Command.SINGLE_SUCCESS;
                })))
                .then(Commands.literal("last")
                        .executes(withReview(reviewSystem, (registry, ctx) -> registry.showLastReview(ctx.getSource())))
                        .then(Commands.literal("reasoning").executes(withReview(reviewSystem,
                                (registry, ctx) -> registry.showLastReasoning(ctx.getSource())))))
                .executes(withReview(reviewSystem, (registry, ctx) -> registry.showHelp(ctx.getSource())));
    }

    private static Command<CommandSourceStack> withReview(Supplier<ChatReviewSystem> reviewSystem,
            ToIntBiFunction<ReviewCommandRegistry, CommandContext<CommandSourceStack>> command) {
        return AdminCommandAccess.adminOnly(ctx -> {
            var review = reviewSystem.get();
            if (review == null) {
                ctx.getSource().sendFailure(Component.translatable("mcai.cmd.control.review.unavailable"));
                return 0;
            }
            return command.applyAsInt(review.getCommandRegistry(), ctx);
        });
    }
    private int handleApproval(CommandSourceStack src, int id, boolean approve) {
        ServerPlayer admin = src.getPlayer(); if (admin == null) return 0;
        if (approve) { var item = approvalQueue.tryApprove(id); if (item != null) { src.sendSuccess(() -> Component.translatable("mcai.review.approve.done", id, item.targetPlayerName, item.action), true); chatReviewSystem.executeApprovedAction(item); return 1; } else { src.sendFailure(Component.translatable("mcai.review.approve.invalid", id)); return 0; } }
        else { var item = approvalQueue.tryReject(id); if (item != null) { src.sendSuccess(() -> Component.translatable("mcai.review.reject.done", id, item.targetPlayerName, item.action), true); return 1; } else { src.sendFailure(Component.translatable("mcai.review.reject.invalid", id)); return 0; } }
    }
    private int showHelp(CommandSourceStack src) {
        src.sendSuccess(() -> Component.translatable("mcai.cmd.help.title"), false);
        src.sendSuccess(() -> Component.translatable("mcai.cmd.help.start"), false);
        src.sendSuccess(() -> Component.translatable("mcai.cmd.help.approve"), false);
        src.sendSuccess(() -> Component.translatable("mcai.cmd.help.reject"), false);
        src.sendSuccess(() -> Component.translatable("mcai.cmd.help.last"), false);
        src.sendSuccess(() -> Component.translatable("mcai.cmd.help.reasoning"), false);
        return Command.SINGLE_SUCCESS;
    }
    private int showLastReview(CommandSourceStack src) {
        String reasoning = reviewEngine.getLastReasoning(); String raw = reviewEngine.getLastRawResponse();
        if (raw.isEmpty()) { src.sendSuccess(() -> Component.translatable("mcai.review.no_records"), false); return Command.SINGLE_SUCCESS; }
        if (!reasoning.isEmpty()) { src.sendSuccess(() -> Component.translatable("mcai.review.ai_reasoning", reasoning.length() > 200 ? reasoning.substring(0, 200)+"..." : reasoning), false); if (reasoning.length() > 200) src.sendSuccess(() -> Component.translatable("mcai.review.ai_reasoning_full"), false); }
        src.sendSuccess(() -> Component.translatable("mcai.review.raw_output", raw.length() > 500 ? raw.substring(0, 500)+"..." : raw), false);
        if (raw.length() > 500) src.sendSuccess(() -> Component.translatable("mcai.review.raw_output_full"), false);
        return Command.SINGLE_SUCCESS;
    }
    private int showLastReasoning(CommandSourceStack src) {
        String reasoning = reviewEngine.getLastReasoning();
        if (reasoning.isEmpty()) { src.sendSuccess(() -> Component.translatable("mcai.review.no_reasoning"), false); }
        else if (reasoning.length() <= 2000) { src.sendSuccess(() -> Component.translatable("mcai.review.ai_reasoning_complete", reasoning), false); }
        else { src.sendSuccess(() -> Component.translatable("mcai.review.ai_reasoning_truncated"), false); src.sendSuccess(() -> Component.translatable("mcai.review.ai_reasoning_head", reasoning.substring(0, 600)), false); src.sendSuccess(() -> Component.translatable("mcai.review.ai_reasoning_tail", reasoning.substring(reasoning.length()-400)), false); }
        return Command.SINGLE_SUCCESS;
    }
}
