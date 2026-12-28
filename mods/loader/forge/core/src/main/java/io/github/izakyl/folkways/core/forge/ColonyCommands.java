package io.github.izakyl.folkways.core.forge;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.github.izakyl.folkways.core.colony.api.ForgeSites;
import io.github.izakyl.folkways.core.colony.api.Settlements;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;

public final class ColonyCommands {
    private ColonyCommands() {
    }

    enum Action { FOUND, REGISTER, UNREGISTER, STOCK, STATUS }

    public static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("folkways");
        // Only guard these branches. Vanilla contributes its own commands at the same root.
        control(root, "found", Action.FOUND);
        control(root, "register", Action.REGISTER);
        control(root, "unregister", Action.UNREGISTER);
        control(root, "status", Action.STATUS);
        control(root, "clear", Action.STOCK);
        root.then(Commands.literal("stock").requires(source -> source.hasPermission(2))
            .then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("item", ItemArgument.item(event.getBuildContext()))
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                        .executes(ctx -> execute(ctx, Action.STOCK,
                            ItemArgument.getItem(ctx, "item").createItemStack(
                                IntegerArgumentType.getInteger(ctx, "count"), false)))))));
        event.getDispatcher().register(root);
    }

    private static void control(LiteralArgumentBuilder<CommandSourceStack> root,
                                String name, Action action) {
        root.then(Commands.literal(name).requires(source -> source.hasPermission(2))
            .then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(ctx -> execute(ctx, action, ItemStack.EMPTY))));
    }

    private static int execute(CommandContext<CommandSourceStack> ctx, Action action, ItemStack target)
        throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        UUID owner = source.getEntity() instanceof ServerPlayer player ? player.getUUID() : Util.NIL_UUID;
        Component result = apply(action, source.getLevel(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
            owner, null, target);
        source.sendSuccess(() -> result, false);
        return 1;
    }

    static Component apply(Action action, ServerLevel level, BlockPos pos, UUID owner,
                           ServerPlayer actor, ItemStack target) throws CommandSyntaxException {
        Settlements settlements = Settlements.get(level);
        if (action == Action.FOUND) {
            settlements.found(owner, pos).orElseThrow(() -> error("occupied"));
            return message("found", pos.toShortString());
        }
        ForgeSites colony = settlements.nearest(pos).orElseThrow(() -> error("missing"));
        if (actor != null && !colony.canManage(actor)) {
            throw error("denied");
        }
        switch (action) {
            case REGISTER -> {
                if (!colony.register(level, pos)) {
                    throw error("container");
                }
                return message("registered", pos.toShortString());
            }
            case UNREGISTER -> {
                if (!colony.unregister(level, pos)) {
                    throw error("unmarked");
                }
                return message("unregistered", pos.toShortString());
            }
            case STOCK -> {
                if (!colony.stock(level, pos, target)) {
                    throw error("unmarked");
                }
                return message("stock", pos.toShortString(), target.getHoverName(), target.getCount());
            }
            default -> {
                return message("status", colony.center().toShortString(), colony.chests().size());
            }
        }
    }

    static Component message(String name, Object... args) {
        return Component.translatable("folkways_core.forge." + name, args);
    }

    private static CommandSyntaxException error(String name) {
        return new SimpleCommandExceptionType(message(name)).create();
    }
}
