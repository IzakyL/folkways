package io.github.izakyl.folkways.core.build.draft;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

final class MountSupport {

    private MountSupport() {
    }

    private static boolean solid(BlockState state, BlockPos at) {
        return state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, at);
    }

    static boolean connected(Commission commission, Drawn.Ready drawn) {
        Map<BlockPos, BlockState> cells = new HashMap<>();
        drawn.draft().cells().forEach(cell -> cells.put(drawn.corner().offset(cell.offset()), cell.state()));
        Set<BlockPos> supported = new HashSet<>();
        var pending = new ArrayDeque<BlockPos>();
        for (var anchor : commission.anchors()) {
            BlockPos at = anchor.block();
            BlockState state = cells.get(at);
            if (state == null) {
                state = commission.world().block(at).orElse(null);
            }
            if (state != null && solid(state, at) && supported.add(at)) {
                pending.add(at);
            }
        }
        while (!pending.isEmpty()) {
            BlockPos at = pending.remove();
            for (Direction direction : Direction.values()) {
                BlockPos next = at.relative(direction);
                BlockState state = cells.get(next);
                if (state != null && solid(state, next) && supported.add(next)) {
                    pending.add(next);
                }
            }
        }
        for (var entry : cells.entrySet()) {
            if (entry.getValue().isAir() || supported.contains(entry.getKey())) {
                continue;
            }
            if (solid(entry.getValue(), entry.getKey())) {
                return false;
            }
            boolean attached = false;
            for (Direction direction : Direction.values()) {
                if (supported.contains(entry.getKey().relative(direction))) {
                    attached = true;
                    break;
                }
            }
            if (!attached) {
                return false;
            }
        }
        return true;
    }
}
