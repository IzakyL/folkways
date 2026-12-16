package io.github.izakyl.folkways.core.travel.internal.graph;

import io.github.izakyl.folkways.core.resident.api.Gait;
import io.github.izakyl.folkways.core.world.api.Realm;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.pathfinder.Node;

final class Ramble {

    private static final double CROWDED = Waypoints.SPACING / 2.0D;

    private static final int MOST_MADE = 32;

    private final ServerLevel level;
    private final Realm realm;
    private final Waypoints net;
    private final Roamer roamer;
    private final long from;

    private final long aim;

    private int spent;

    Ramble(ServerLevel level, Realm realm, Waypoints net, Roamer roamer, long from) {
        this(level, realm, net, roamer, from, from);
    }

    // A ramble with an aim leans its sweep that way, laying ways toward it rather than all round.
    Ramble(ServerLevel level, Realm realm, Waypoints net, Roamer roamer, long from, long aim) {
        this.level = level;
        this.realm = realm;
        this.net = net;
        this.roamer = roamer;
        this.from = from;
        this.aim = aim;
    }

    int spent() {
        return spent;
    }

    int run(long now, int limit) {
        if (aim != from) {
            return toward(now, limit);
        }
        Optional<TerrainReading> read =
            Look.at(level, realm, roamer, from, Set.of(), BlockPos.of(from), true, limit);
        if (read.isEmpty()) {
            return 0;
        }
        spent = read.get().swept().visited();
        return harvest(read.get(), read.get().swept().walked(), now);
    }

    // Leaning toward the aim, the sweep stops at the first point of another piece it comes to (or the aim, or as near
    // as it got), and the ways are laid along the trail it took there.
    private int toward(long now, int limit) {
        int start = net.reaching(from);
        Optional<TerrainReading> read = Look.at(level, realm, roamer, from, Set.of(BlockPos.of(aim)),
            cell -> {
                int there = net.reaching(cell);
                return there >= 0 && (start < 0 || net.apart(start, there));
            }, BlockPos.of(aim), false, limit);
        if (read.isEmpty()) {
            return 0;
        }
        spent = read.get().swept().visited();
        return harvest(read.get(), read.get().swept().nodes(), now);
    }

    private int harvest(TerrainReading read, java.util.List<Node> swept, long now) {
        Map<Node, Integer> anchor = new HashMap<>();
        Map<Node, Double> since = new HashMap<>();
        Map<Node, Double> elapsed = new HashMap<>();
        Map<Node, LongSet> terrain = new HashMap<>();
        LongArrayList made = new LongArrayList();
        IntArrayList madeAt = new IntArrayList();
        int laid = 0;
        for (Node node : swept) {
            Optional<BlockPos> mine = read.on().toLocal(new BlockPos(node.x, node.y, node.z));
            if (mine.isEmpty()) {
                continue;
            }
            BlockPos cell = mine.get();
            int standing = net.reaching(cell.asLong());
            Node came = node.cameFrom;
            if (came == null) {
                int id = standing >= 0 ? standing : net.admit(cell.asLong(), now);
                anchor.put(node, id);
                since.put(node, Math.sqrt(cell.distSqr(BlockPos.of(net.cellOf(id)))));
                elapsed.put(node, since.get(node));
                terrain.put(node, net.attachmentWitness(cell.asLong(), id));
                continue;
            }
            Integer held = anchor.get(came);
            if (held == null) {
                continue;
            }
            Optional<BlockPos> past = read.on().toLocal(came.asBlockPos());
            if (past.isEmpty()) {
                continue;
            }
            LongSet witness = Waypoints.together(terrain.get(came), net.witness(past.get().asLong(), cell.asLong()));
            double run = since.get(came) + node.distanceTo(came);
            double costRun = elapsed.get(came) + Sweep.walkedCost(node);
            int beside = standing >= 0 ? -1 : crowding(made, madeAt, cell);
            if (standing < 0 && (run < Waypoints.SPACING || beside < 0 && made.size() >= MOST_MADE)) {
                net.remember(cell.asLong(), held, now, witness);
                anchor.put(node, held);
                since.put(node, run);
                elapsed.put(node, costRun);
                terrain.put(node, witness);
                continue;
            }
            int id;
            if (standing >= 0) {
                id = standing;
            } else if (beside >= 0) {
                id = beside;
            } else {
                id = net.admit(cell.asLong(), now);
                made.add(cell.asLong());
                madeAt.add(id);
            }
            double drift = Math.sqrt(cell.distSqr(BlockPos.of(net.cellOf(id))));
            LongSet landing = net.attachmentWitness(cell.asLong(), id);
            if (id != held) {
                int cost = Math.max(1, (int) Math.round((costRun + drift) / Gait.BLOCKS_PER_TICK));
                net.linkAtMost(held, id, cost, now, Waypoints.together(witness, landing));
                net.linkAtMost(id, held, cost, now, Waypoints.together(witness, landing));
                laid++;
            }
            anchor.put(node, id);
            since.put(node, drift);
            elapsed.put(node, drift);
            terrain.put(node, landing);
        }
        return laid;
    }

    private static int crowding(LongArrayList made, IntArrayList madeAt, BlockPos cell) {
        for (int at = made.size() - 1; at >= 0; at--) {
            if (cell.distSqr(BlockPos.of(made.getLong(at))) <= CROWDED * CROWDED) {
                return madeAt.getInt(at);
            }
        }
        return -1;
    }
}
