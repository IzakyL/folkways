package io.github.izakyl.folkways.core.world.api;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityMobGriefingEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;

public final class ChangeCauses {

    private static final Map<ServerLevel, Set<BlockPos>> DAMAGE = new WeakHashMap<>();
    private static final Map<ServerLevel, Set<BlockPos>> OBSERVED = new WeakHashMap<>();
    private static final Map<ServerLevel, Set<BlockPos>> RESIDENT = new WeakHashMap<>();
    private static final Map<ServerLevel, Set<BlockPos>> GROWTH = new WeakHashMap<>();
    private static final Map<ServerLevel, Set<BlockPos>> ACCEPT = new WeakHashMap<>();
    private static final Map<ServerLevel, Map<BlockPos, List<BlockEvent.EntityPlaceEvent>>> PLACED = new WeakHashMap<>();

    private static final Map<ServerLevel, Long2ObjectOpenHashMap<Object2IntOpenHashMap<BlockPos>>> INTEREST
        = new WeakHashMap<>();

    /** Start recording changes at these cells, until the returned handle is closed. */
    private static Runnable register(ServerLevel level, Set<BlockPos> cells) {
        Set<BlockPos> covered = new HashSet<>();
        cells.forEach(cell -> covered.add(cell.immutable()));
        if (covered.isEmpty()) {
            return () -> { };
        }
        var sections = INTEREST.computeIfAbsent(level, ignored -> new Long2ObjectOpenHashMap<>());
        for (BlockPos cell : covered) {
            sections.computeIfAbsent(SectionPos.asLong(cell), ignored -> new Object2IntOpenHashMap<>())
                .addTo(cell, 1);
        }
        return new Runnable() {
            private boolean closed;

            @Override
            public void run() {
                if (closed) {
                    return;
                }
                closed = true;
                for (BlockPos cell : covered) {
                    long key = SectionPos.asLong(cell);
                    var positions = sections.get(key);
                    if (positions.addTo(cell, -1) == 1) {
                        positions.removeInt(cell);
                    }
                    if (positions.isEmpty()) {
                        sections.remove(key);
                    }
                }
                if (sections.isEmpty()) {
                    INTEREST.remove(level, sections);
                }
            }
        };
    }

    private static boolean interested(ServerLevel level, BlockPos pos) {
        var sections = INTEREST.get(level);
        if (sections == null) {
            return false;
        }
        var cells = sections.get(SectionPos.asLong(pos));
        return cells != null && cells.containsKey(pos);
    }

    private static boolean nearInterest(ServerLevel level, BlockPos center) {
        var sections = INTEREST.get(level);
        if (sections == null) {
            return false;
        }
        for (int x = (center.getX() - 2) >> 4; x <= (center.getX() + 2) >> 4; x++) {
            for (int y = (center.getY() - 2) >> 4; y <= (center.getY() + 3) >> 4; y++) {
                for (int z = (center.getZ() - 2) >> 4; z <= (center.getZ() + 2) >> 4; z++) {
                    if (sections.containsKey(SectionPos.asLong(x, y, z))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @FunctionalInterface
    public interface Listener {
        void changed(ServerLevel level, BlockPos pos, Cause cause);
    }

    /** Register the cells and observe their writes with one shared, long-lived watch. */
    public static Runnable interest(ServerLevel level, Set<BlockPos> cells) {
        Runnable unregister = register(level, cells);
        BlockWatch.Handle handle = BlockWatch.immediate(level, BlockWatch.Shape.cells(cells), Interests.ANY, changes -> {
            for (var change : changes) {
                if (!change.rebuild()) {
                    changed(level, change.cell());
                }
            }
        });
        return () -> {
            unregister.run();
            handle.close();
        };
    }

    private static final List<Listener> LISTENERS = new ArrayList<>();

    public static Runnable listen(Listener listener) {
        LISTENERS.add(listener);
        return () -> LISTENERS.remove(listener);
    }

    private ChangeCauses() {
    }

    public static void install() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeCauses::explode);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeCauses::broken);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeCauses::placed);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeCauses::grief);

    }

    private static void explode(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && INTEREST.containsKey(level)) {
            event.getAffectedBlocks().forEach(pos -> mark(DAMAGE, level, pos));
        }
    }

    private static void broken(BlockEvent.BreakEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level
                && !(event.getPlayer() instanceof FakePlayer)) {
            mark(ACCEPT, level, event.getPos());
        }
    }

    private static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Player
                && !(event.getEntity() instanceof FakePlayer) && INTEREST.containsKey(level)) {
            if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
                multi.getReplacedBlockSnapshots().forEach(snapshot -> placement(level, snapshot, event));
            } else {
                placement(level, event.getBlockSnapshot(), event);
            }
        }
    }

    private static void placement(ServerLevel level, BlockSnapshot snapshot, BlockEvent.EntityPlaceEvent event) {
        // Placement events follow the write. Keep the snapshot's evidence, but check the final cancellation
        // state when reading the cause: another listener at the same priority can still cancel the event.
        if (interested(level, snapshot.getPos()) && snapshot.getReplacedBlock() != snapshot.getCurrentBlock()) {
            PLACED.computeIfAbsent(level, ignored -> new HashMap<>())
                .computeIfAbsent(snapshot.getPos().immutable(), ignored -> new ArrayList<>()).add(event);
        }
    }

    private static boolean acceptedPlacement(ServerLevel level, BlockPos pos) {
        return PLACED.getOrDefault(level, Map.of()).getOrDefault(pos, List.of()).stream()
            .anyMatch(event -> !event.isCanceled());
    }

    private static void grief(EntityMobGriefingEvent event) {
        if (Griefing.allowed(event) && event.getEntity() instanceof Monster
                && event.getEntity().level() instanceof ServerLevel level && INTEREST.containsKey(level)) {
            BlockPos center = event.getEntity().blockPosition();
            if (!nearInterest(level, center)) {
                return;
            }
            BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 3, 2))
                .forEach(pos -> mark(DAMAGE, level, pos));
        }
    }

    private static int residentWrites;
    private static int growthWrites;

    public static <T> T resident(java.util.function.Supplier<T> work) {
        residentWrites++;
        try {
            return work.get();
        } finally {
            residentWrites--;
        }
    }

    public static void growth(Runnable work) {
        growthWrites++;
        try {
            work.run();
        } finally {
            growthWrites--;
        }
    }

    public static void changed(ServerLevel level, BlockPos pos) {
        if (!interested(level, pos)) {
            return;
        }
        mark(OBSERVED, level, pos);
        if (residentWrites > 0) {
            mark(RESIDENT, level, pos);
        } else if (RESIDENT.containsKey(level)) {
            RESIDENT.get(level).remove(pos);
        }
        if (growthWrites > 0) {
            mark(GROWTH, level, pos);
        } else if (GROWTH.containsKey(level)) {
            GROWTH.get(level).remove(pos);
        }
    }

    public static void environmental(LevelAccessor world, BlockPos pos) {
        if (world instanceof ServerLevel level) {
            mark(DAMAGE, level, pos);
        }
    }

    public enum Cause {
        PLAYER, ENVIRONMENT, RESIDENT, GROWTH, UNKNOWN
    }

    public static boolean observed(ServerLevel level, BlockPos pos) {
        return OBSERVED.getOrDefault(level, Set.of()).contains(pos) || acceptedPlacement(level, pos);
    }

    public static Cause cause(ServerLevel level, BlockPos pos) {
        if (ACCEPT.getOrDefault(level, Set.of()).contains(pos) || acceptedPlacement(level, pos)) {
            return Cause.PLAYER;
        }
        if (RESIDENT.getOrDefault(level, Set.of()).contains(pos)) {
            return Cause.RESIDENT;
        }
        if (DAMAGE.getOrDefault(level, Set.of()).contains(pos)
                && OBSERVED.getOrDefault(level, Set.of()).contains(pos)) {
            return Cause.ENVIRONMENT;
        }
        if (GROWTH.getOrDefault(level, Set.of()).contains(pos)) {
            return Cause.GROWTH;
        }
        return Cause.UNKNOWN;
    }

    private static long markAttempts;

    public static long markAttempts() {
        return markAttempts;
    }

    private static void mark(Map<ServerLevel, Set<BlockPos>> changes, ServerLevel level, BlockPos pos) {
        if (!interested(level, pos)) {
            return;
        }
        markAttempts++;
        RegionalHookMetrics.marked(level, pos);
        changes.computeIfAbsent(level, ignored -> new HashSet<>()).add(pos.immutable());
    }

    public static void reconcile(MinecraftServer server) {
        if (PLACED.isEmpty() && OBSERVED.isEmpty() && DAMAGE.isEmpty() && ACCEPT.isEmpty()
                && RESIDENT.isEmpty() && GROWTH.isEmpty()) {
            return;
        }
        PLACED.forEach((level, cells) -> {
            if (level.getServer() == server) {
                cells.keySet().forEach(pos -> {
                    if (acceptedPlacement(level, pos)) {
                        mark(OBSERVED, level, pos);
                    }
                });
            }
        });
        OBSERVED.forEach((level, cells) -> {
            if (level.getServer() == server) {
                for (BlockPos cell : cells) {
                    Cause cause = cause(level, cell);
                    for (Listener listener : List.copyOf(LISTENERS)) {
                        listener.changed(level, cell, cause);
                    }
                }
            }
        });
        RESIDENT.keySet().removeIf(level -> level.getServer() == server);
        GROWTH.keySet().removeIf(level -> level.getServer() == server);
        DAMAGE.keySet().removeIf(level -> level.getServer() == server);
        ACCEPT.keySet().removeIf(level -> level.getServer() == server);
        PLACED.keySet().removeIf(level -> level.getServer() == server);
        OBSERVED.keySet().removeIf(level -> level.getServer() == server);

    }
}
