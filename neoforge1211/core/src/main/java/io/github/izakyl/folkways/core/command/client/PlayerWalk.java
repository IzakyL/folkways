package io.github.izakyl.folkways.core.command.client;

import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Click-to-walk for the local player, using ordinary player movement rather than teleportation. */
final class PlayerWalk {

    private record Step(BlockPos cell, int cost, double score) {
    }

    private final ArrayDeque<WorldPos> route = new ArrayDeque<>();
    private double nearest = Double.POSITIVE_INFINITY;
    private int stalled;

    boolean start(LocalPlayer player, WorldPos goal) {
        clear();
        WorldPos start = WorldSpaces.at(player);
        if (!start.sameRealm(goal) || start.cell().distSqr(goal.cell()) > 128 * 128) {
            return false;
        }
        Map<BlockPos, BlockPos> previous = new HashMap<>();
        Map<BlockPos, Integer> costs = new HashMap<>();
        PriorityQueue<Step> frontier = new PriorityQueue<>(java.util.Comparator.comparingDouble(Step::score));
        frontier.add(new Step(start.cell(), 0, 0));
        costs.put(start.cell(), 0);
        while (!frontier.isEmpty() && costs.size() < 4096) {
            Step next = frontier.remove();
            if (next.cost() != costs.get(next.cell())) {
                continue;
            }
            if (next.cell().equals(goal.cell())) {
                for (BlockPos cell = goal.cell(); !cell.equals(start.cell()); cell = previous.get(cell)) {
                    route.addFirst(start.at(cell));
                }
                return true;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                for (int dy : new int[]{0, 1, -1}) {
                    BlockPos cell = next.cell().relative(direction).offset(0, dy, 0);
                    if (!walkable(player, start.at(cell))) {
                        continue;
                    }
                    int cost = next.cost() + 1 + Math.abs(dy);
                    if (cost < costs.getOrDefault(cell, Integer.MAX_VALUE)) {
                        costs.put(cell, cost);
                        previous.put(cell, next.cell());
                        frontier.add(new Step(cell, cost, cost + Math.sqrt(cell.distSqr(goal.cell()))));
                    }
                }
            }
        }
        return false;
    }

    private static boolean walkable(LocalPlayer player, WorldPos at) {
        return at.in(player.level()) && player.level().hasChunkAt(at.block(player.level()))
            && Footing.withFeetAt(player.level(), at.block(player.level()))
            && player.level().getFluidState(at.block(player.level())).isEmpty();
    }

    void input(LocalPlayer player, Input input) {
        while (!route.isEmpty()) {
            WorldPos next = route.getFirst();
            Vec3 position = WorldSpaces.world(player.level(), next).orElse(null);
            if (position == null || !walkable(player, next) || player.isPassenger()) {
                clear();
                return;
            }
            Vec3 delta = position.subtract(player.position());
            double distance = delta.horizontalDistanceSqr();
            if (distance < .09 && WorldSpaces.at(player).cell().getY() == next.cell().getY()) {
                route.removeFirst();
                nearest = Double.POSITIVE_INFINITY;
                stalled = 0;
                continue;
            }
            if (distance + .01 < nearest) {
                nearest = distance;
                stalled = 0;
            } else if (++stalled > 30) {
                clear();
                return;
            }
            float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
            player.setYRot(yaw);
            input.up = true;
            input.down = input.left = input.right = false;
            input.forwardImpulse = 1;
            input.leftImpulse = 0;
            input.jumping = next.cell().getY() > WorldSpaces.at(player).cell().getY();
            return;
        }
    }

    void clear() {
        route.clear();
        nearest = Double.POSITIVE_INFINITY;
        stalled = 0;
    }
}
