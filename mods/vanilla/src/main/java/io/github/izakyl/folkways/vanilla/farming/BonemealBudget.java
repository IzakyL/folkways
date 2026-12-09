package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.front.api.PastDay;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

final class BonemealBudget {

    private final FieldChores chores;

    // A plot's daily allowance is transient: reloading the colony starts a fresh allowance.
    private long day = Long.MIN_VALUE;
    private int used;
    private int cap;
    private Set<BlockPos> allowed = Set.of();
    // Bone meal can fail its roll (a sapling grows about half the time), so a stand is given up for the day only after
    // this many applications in a row that left it unchanged.
    static final int MISSES = 6;
    private final Map<BlockPos, Integer> misses = new HashMap<>();
    private final Map<BlockPos, Integer> passes = new HashMap<>();

    BonemealBudget(Runnable changed, PastDay made) {
        chores = new FieldChores("fertilize", chore -> new BonemealNode(chore, this), changed, made);
    }

    FieldChores chores() {
        return chores;
    }

    void cap(int cap) {
        this.cap = cap;
    }

    boolean enabled() {
        return cap > 0;
    }

    int used(ServerLevel level) {
        long today = level.getDayTime() / 24000;
        if (day != today) {
            day = today;
            used = 0;
            misses.clear();
            passes.clear();
        }
        return used;
    }

    boolean canFeed(ServerLevel level, BlockPos ground) {
        return used(level) < cap && misses.getOrDefault(ground, 0) < MISSES;
    }

    void record(BlockPos ground, boolean changed, int amount) {
        used += amount;
        if (changed) misses.remove(ground);
        else misses.merge(ground, 1, Integer::sum);
        passes.merge(ground, 1, Integer::sum);
    }

    boolean permits(BlockPos ground) {
        return allowed.contains(ground);
    }

    void close() {
        allowed = Set.of();
        chores.close();
    }

    void plan(ServerLevel level, Crop crop, List<Job> targets, Set<BlockPos> allowed) {
        this.allowed = Set.copyOf(allowed);
        int remaining = Math.max(0, cap - used(level) - chores.busyCells());
        // Give each stand a turn before another pass, with the youngest growth first.
        targets.sort(Comparator.comparingInt((Job job) -> passes.getOrDefault(job.cell(), 0))
            .thenComparingInt(job -> age(level.getBlockState(job.cell().above()))));
        List<Job> chosen = new ArrayList<>(targets.subList(0, Math.min(remaining, targets.size())));
        List<Job> groups = new ArrayList<>();
        while (!chosen.isEmpty()) {
            Job first = chosen.removeFirst();
            List<BlockPos> cells = new ArrayList<>(first.cells());
            Set<WorldPos> feet = new LinkedHashSet<>(first.footings().cells());
            // Join neighbours only if one stance can reach the entire group.
            boolean added;
            do {
                added = false;
                for (var it = chosen.iterator(); it.hasNext();) {
                    Job next = it.next();
                    if (cells.stream().noneMatch(at -> at.distManhattan(next.cells().getFirst()) == 1)) continue;
                    Set<WorldPos> common = new LinkedHashSet<>(feet);
                    common.retainAll(next.footings().cells());
                    if (common.isEmpty()) continue;
                    cells.addAll(next.cells());
                    feet = common;
                    it.remove();
                    added = true;
                }
            } while (added);
            groups.add(new Job(first.ground(), cells, Stances.of(feet).orElseThrow(), first.cell()));
        }
        chores.settle(crop, groups, allowed);
    }

    private static int age(BlockState state) {
        for (var property : state.getProperties()) {
            if (property instanceof IntegerProperty integer
                    && (integer.getName().equals("age") || integer.getName().equals("stage"))) {
                return state.getValue(integer);
            }
        }
        return 0;
    }
}
