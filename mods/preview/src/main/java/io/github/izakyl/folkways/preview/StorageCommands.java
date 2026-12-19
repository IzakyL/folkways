package io.github.izakyl.folkways.preview;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.solve.api.Ballistics;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

public final class StorageCommands {
    private StorageCommands() {
    }

    public interface StoreTargets {
        boolean found(BlockPos pos);

        BlockPos center();

        Map<BlockPos, ItemStack> targets();

        boolean register(BlockPos pos);

        Set<BlockPos> workshops();

        boolean workshop(BlockPos pos);

        boolean unregister(BlockPos pos);

        boolean stock(BlockPos pos, ItemStack target);

        default ItemStack target(BlockPos pos) {
            return targets().get(pos);
        }
    }

    @FunctionalInterface
    public interface ItemFactory {
        ItemStack create(ItemInput item, int count) throws CommandSyntaxException;
    }

    private enum Action { FOUND, WORKSHOP, REGISTER, UNREGISTER, STOCK, CLEAR, STATUS }

    public static void register(LiteralArgumentBuilder<CommandSourceStack> root, CommandBuildContext buildContext,
            Function<ServerLevel, StoreTargets> resolve, ItemFactory create) {
        for (Action action : Action.values()) {
            var position = Commands.argument("pos", BlockPosArgument.blockPos());
            if (action == Action.STOCK) {
                position.then(Commands.argument("item", ItemArgument.item(buildContext))
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                        .executes(ctx -> store(ctx, action, resolve.apply(ctx.getSource().getLevel()), create))));
            } else {
                position.executes(ctx -> store(ctx, action, resolve.apply(ctx.getSource().getLevel()), create));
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
    }

    private static int store(CommandContext<CommandSourceStack> ctx, Action action,
            StoreTargets orders, ItemFactory create) throws CommandSyntaxException {
        var source = ctx.getSource();
        var level = source.getLevel();
        var pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
        if (action == Action.FOUND) {
            if (!orders.found(pos)) {
                throw error("A colony already exists in this dimension");
            }
            source.sendSuccess(() -> Component.literal("Founded colony at " + pos.toShortString()), false);
            return 1;
        }
        if (orders.center() == null || orders.center().distSqr(pos) > 64 * 64) {
            throw error("No colony within 64 blocks");
        }
        if (action == Action.UNREGISTER) {
            if (!orders.unregister(pos)) throw error("Location not registered");
            source.sendSuccess(() -> Component.literal("Removed registration at " + pos.toShortString()), false);
            return 1;
        }
        if (action == Action.WORKSHOP) {
            if (!level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE)) {
                throw error("Expected a crafting table");
            }
            if (!orders.workshop(pos)) throw error("Already registered");
            source.sendSuccess(() -> Component.literal("Workshop at " + pos.toShortString()), false);
            return 1;
        }
        var entity = level.getBlockEntity(pos);
        if (!(entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)) {
            throw error("Expected a chest or barrel");
        }
        if (action == Action.REGISTER && !orders.register(pos)) throw error("Already registered");
        if (action == Action.STOCK || action == Action.CLEAR) {
            var requested = action == Action.CLEAR ? ItemStack.EMPTY
                : create.create(ItemArgument.getItem(ctx, "item"), IntegerArgumentType.getInteger(ctx, "count"));
            if (!orders.stock(pos, requested)) throw error("Store not registered");
        }
        var target = orders.target(pos);
        if (target == null) throw error("Store not registered");
        if (target.isEmpty()) {
            source.sendSuccess(() -> Component.literal("Registered store at " + pos.toShortString()), false);
            return 1;
        }
        int count = count((Container) entity, target);
        source.sendSuccess(() -> Component.literal("Stock " + count + "/" + target.getCount() + " ")
            .append(target.getHoverName()), false);
        return action == Action.STATUS ? count : 1;
    }

    private static int count(Container container, ItemStack target) {
        int count = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (StackIdentity.same(stack, target)) count += stack.getCount();
        }
        return count;
    }

    private static CommandSyntaxException error(String message) {
        return new SimpleCommandExceptionType(Component.literal(message)).create();
    }
}
