package io.github.izakyl.folkways.core.world.api;

import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;

public final class ChangeEvents {
    private static final ThreadLocal<Placement> PLACING = new ThreadLocal<>();

    private static final class Placement {
        final ServerLevel level;
        boolean accepted;

        Placement(ServerLevel level) {
            this.level = level;
        }
    }

    private ChangeEvents() {
    }

    static void install() {
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel level && !(player instanceof FakePlayer)) {
                ChangeCauses.broken(level, pos);
            }
        });
    }

    // A single placement can write multiple cells (doors, beds). Track only its synchronous writes.
    public static InteractionResult place(BlockPlaceContext context, Supplier<InteractionResult> action) {
        if (!(context.getLevel() instanceof ServerLevel level) || !ChangeCauses.watching(level)) {
            return action.get();
        }
        Placement previous = PLACING.get();
        Placement placement = new Placement(level);
        try {
            PLACING.set(context.getPlayer() == null || context.getPlayer() instanceof FakePlayer ? null : placement);
            InteractionResult result = action.get();
            placement.accepted = result.consumesAction();
            return result;
        } finally {
            if (previous == null) {
                PLACING.remove();
            } else {
                PLACING.set(previous);
            }
        }
    }

    public static void placed(Level level, BlockPos pos) {
        Placement placement = PLACING.get();
        if (placement != null && placement.level == level && ChangeCauses.interested(placement.level, pos)) {
            ChangeCauses.placement(placement.level, pos, () -> !placement.accepted);
        }
    }

    public static void explosion(Level level, List<BlockPos> blocks) {
        if (level instanceof ServerLevel server && ChangeCauses.watching(server)) {
            blocks.forEach(pos -> ChangeCauses.environmental(server, pos));
        }
    }
}
