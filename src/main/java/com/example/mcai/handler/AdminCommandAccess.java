package com.example.mcai.handler;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

public final class AdminCommandAccess {
    private AdminCommandAccess() {}

    public static LiteralArgumentBuilder<CommandSourceStack> literal(String name) {
        return Commands.literal(name).requires(Commands.hasPermission(
                new PermissionCheck.Require(Permissions.COMMANDS_MODERATOR)));
    }

    public static Command<CommandSourceStack> adminOnly(Command<CommandSourceStack> command) {
        return ctx -> {
            if (!CommandExecutionService.isAdminOrConsole(ctx.getSource())) {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand().create();
            }
            return command.run(ctx);
        };
    }

    public static Command<CommandSourceStack> playerAdminOnly(Command<CommandSourceStack> command) {
        return adminOnly(ctx -> {
            if (ctx.getSource().getPlayer() == null) {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand().create();
            }
            return command.run(ctx);
        });
    }

    public static SuggestionProvider<CommandSourceStack> adminSuggestions(
            ServerOnlyCustomSuggestion suggestions) {
        return SuggestionProviders.serverOnly((server, ctx, builder) -> {
            if (ctx.getSource().entity() instanceof ServerPlayer player
                    && !CommandExecutionService.isAdmin(player, server)) {
                return Suggestions.empty();
            }
            return suggestions.generate(server, ctx, builder);
        });
    }
}
