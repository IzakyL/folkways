package io.github.izakyl.folkways.core.travel.internal.graph;

import io.github.izakyl.folkways.core.resident.api.Search;
import io.github.izakyl.folkways.core.travel.internal.PathfindingLoad;
import io.github.izakyl.folkways.core.world.api.Closures;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.Structures;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.PathNavigationRegion;

final class Look {

    private Look() {
    }

    static Optional<TerrainReading> at(ServerLevel level, Realm realm, Roamer roamer, long from,
                                Set<BlockPos> arriving, BlockPos aim, boolean wide) {
        return at(level, realm, roamer, from, arriving, aim, wide, Sweep.MOST_VISITED);
    }

    static Optional<TerrainReading> at(ServerLevel level, Realm realm, Roamer roamer, long from,
                                Set<BlockPos> arriving, BlockPos aim, boolean wide, int limit) {
        return at(level, realm, roamer, from, arriving, cell -> false, aim, wide, limit);
    }

    static Optional<TerrainReading> at(ServerLevel level, Realm realm, Roamer roamer, long from,
                                Set<BlockPos> arriving, LongPredicate landing, BlockPos aim, boolean wide,
                                int limit) {
        Ground standing = Ground.of(level, realm).orElse(null);
        if (standing == null) {

            return Optional.empty();
        }
        BlockPos at = standing.toStorage(BlockPos.of(from));
        int reach = (int) Sweep.RANGE + Sweep.MARGIN;
        BlockPos min = at.offset(-reach, -reach, -reach);
        BlockPos max = at.offset(reach, reach, reach);
        Ground here = standing;
        PathNavigationRegion region = Structures.region(level, min, max);
        PathfindingLoad.searchStarting(level);
        Set<BlockPos> ends = new LinkedHashSet<>(arriving.size());
        for (BlockPos goal : arriving) {
            ends.add(here.toStorage(goal));
        }
        LongPredicate local = here instanceof Ground.Open ? landing
            : storage -> here.toLocal(BlockPos.of(storage)).map(cell -> landing.test(cell.asLong())).orElse(false);
        return Optional.of(new TerrainReading(here, Sweep.from(region, roamer.body(),
            roamer.locomotion().newEvaluator(Search.from(at)), ends, local, closed(level, realm, here, true),
            closed(level, realm, here, false), here.toStorage(aim), wide, limit)));
    }

    /** Verify the native part of a journey through a changing work area, without adding public waypoints. */
    static boolean nativeWalk(ServerLevel level, Roamer roamer, WorldPos from, WorldPos to) {
        if (!from.sameRealm(to)) {
            return false;
        }
        Ground ground = Ground.of(level, from.realm()).orElse(null);
        if (ground == null) {
            return false;
        }
        BlockPos start = ground.toStorage(from.cell());
        BlockPos end = ground.toStorage(to.cell());
        int reach = (int) Sweep.RANGE + Sweep.MARGIN;
        if (start.distSqr(end) > Sweep.RANGE * Sweep.RANGE) {
            return false;
        }
        PathNavigationRegion region = Structures.region(level, start.offset(-reach, -reach, -reach),
            start.offset(reach, reach, reach));
        var barriers = Closures.in(level).stream().filter(Closures.Closed::impassable)
            .filter(one -> one.realm().equals(from.realm())).toList();
        LongPredicate blocked = cell -> ground.toLocal(BlockPos.of(cell))
            .filter(at -> barriers.stream().anyMatch(barrier -> barrier.box().isInside(at))).isPresent();
        PathfindingLoad.searchStarting(level);
        return Sweep.from(region, roamer.body(), roamer.locomotion().newEvaluator(Search.from(start)), Set.of(end),
            cell -> false, blocked, cell -> false, end, false, Sweep.MOST_VISITED).reached();
    }

    private static LongPredicate closed(ServerLevel level, Realm realm, Ground here, boolean impassable) {
        var boxes = Closures.in(level).stream().filter(one -> one.impassable() == impassable && one.realm().equals(realm))
            .map(Closures.Closed::box).toList();
        if (boxes.isEmpty()) {
            return cell -> false;
        }
        return cell -> here.toLocal(BlockPos.of(cell))
            .filter(at -> boxes.stream().anyMatch(box -> box.isInside(at))).isPresent();
    }
}
