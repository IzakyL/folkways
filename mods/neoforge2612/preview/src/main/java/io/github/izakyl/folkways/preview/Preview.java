package io.github.izakyl.folkways.preview;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.github.izakyl.folkways.core.solve.api.Ballistics;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod("folkways_preview")
public final class Preview {
    public Preview() {
        NeoForge.EVENT_BUS.addListener(Preview::register);
    }

    private enum Action { REGISTER, UNREGISTER, STOCK, CLEAR, STATUS }

    private static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("folkways").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
        for (Action action : Action.values()) {
            var position = Commands.argument("pos", BlockPosArgument.blockPos());
            if (action == Action.STOCK) {
                position.then(Commands.argument("item", ItemArgument.item(event.getBuildContext()))
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                        .executes(ctx -> store(ctx, action))));
            } else {
                position.executes(ctx -> store(ctx, action));
            }
            root.then(Commands.literal(action.name().toLowerCase(Locale.ROOT)).then(position));
        }
        root.then(Commands.literal("ballistics").then(Commands.argument("target", Vec3Argument.vec3(false))
            .executes(ctx -> {
                var source = ctx.getSource();
                var offset = Vec3Argument.getVec3(ctx, "target").subtract(source.getPosition());
                var shots = Ballistics.solve(new Ballistics.Model(2, 0.05, 0.99), offset);
                if (shots.isEmpty()) throw error("Target out of range");
                for (var shot : shots) {
                    source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                        "Yaw %.3f, elevation %.3f, flight %.3f ticks",
                        shot.aim().yaw(), shot.aim().pitch(), shot.ticks())), false);
                }
                return shots.size();
            })));
        event.getDispatcher().register(root);
    }

    private static int store(CommandContext<CommandSourceStack> ctx, Action action) throws CommandSyntaxException {
        var source = ctx.getSource();
        var level = source.getLevel();
        var pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
        var orders = level.getDataStorage().computeIfAbsent(StockOrders.TYPE);
        if (action == Action.UNREGISTER) {
            if (!orders.unregister(pos)) throw error("Store not registered");
            source.sendSuccess(() -> Component.literal("Removed store at " + pos.toShortString()), false);
            return 1;
        }
        var entity = level.getBlockEntity(pos);
        if (!(entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)) {
            throw error("Expected a chest or barrel");
        }
        if (action == Action.REGISTER && !orders.register(pos)) throw error("Already registered");
        if (action == Action.STOCK || action == Action.CLEAR) {
            var requested = action == Action.CLEAR ? ItemStack.EMPTY
                : ItemArgument.getItem(ctx, "item").createItemStack(IntegerArgumentType.getInteger(ctx, "count"));
            if (!orders.stock(pos, requested)) throw error("Store not registered");
        }
        var target = orders.target(pos);
        if (target == null) throw error("Store not registered");
        if (target.isEmpty()) {
            source.sendSuccess(() -> Component.literal("Registered store at " + pos.toShortString()), false);
            return 1;
        }
        int count = StockOrders.count((Container) entity, target);
        source.sendSuccess(() -> Component.literal("Stock " + count + "/" + target.getCount() + " ")
            .append(target.getHoverName()), false);
        return action == Action.STATUS ? count : 1;
    }

    private static CommandSyntaxException error(String message) {
        return new SimpleCommandExceptionType(Component.literal(message)).create();
    }
}
