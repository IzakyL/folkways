package io.github.izakyl.folkways.core.world.api;

import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

public final class ChangeCauses {

    private static final Map<ServerLevel, Set<BlockPos>> DAMAGE = new WeakHashMap<>();
    private static final Map<ServerLevel, Set<BlockPos>> OBSERVED = new WeakHashMap<>();
    private static final Map<ServerLevel, Set<BlockPos>> RESIDENT = new WeakHashMap<>();
    private static final Map<ServerLevel, Set<BlockPos>> ACCEPT = new WeakHashMap<>();

    @FunctionalInterface
    public interface Listener {
        void changed(ServerLevel level, BlockPos pos, Cause cause);
    }

    private static final List<Listener> LISTENERS = new ArrayList<>();

    public static Runnable listen(Listener listener) {
        LISTENERS.add(listener);
        return () -> LISTENERS.remove(listener);
    }

    private ChangeCauses() {
    }

    public static void install() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeCauses::explode);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeCauses::broken);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeCauses::placed);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeCauses::grief);

    }

    private static void explode(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) {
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
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Player
                && !(event.getEntity() instanceof FakePlayer)) {
            if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
                multi.getReplacedBlockSnapshots().forEach(snapshot -> mark(ACCEPT, level, snapshot.getPos()));
            } else {
                mark(ACCEPT, level, event.getPos());
            }
        }
    }

    private static void grief(EntityMobGriefingEvent event) {
        if (event.canGrief() && event.getEntity() instanceof Monster
                && event.getEntity().level() instanceof ServerLevel level) {
            BlockPos center = event.getEntity().blockPosition();
            BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 3, 2))
                .forEach(pos -> mark(DAMAGE, level, pos));
        }
    }

    private static int residentWrites;

    public static <T> T resident(java.util.function.Supplier<T> work) {
        residentWrites++;
        try {
            return work.get();
        } finally {
            residentWrites--;
        }
    }

    public static void changed(ServerLevel level, BlockPos pos) {
        mark(OBSERVED, level, pos);
        if (residentWrites > 0) {
            mark(RESIDENT, level, pos);
        }
    }

    public static void environmental(LevelAccessor world, BlockPos pos) {
        if (world instanceof ServerLevel level) {
            mark(DAMAGE, level, pos);
        }
    }

    public enum Cause {
        PLAYER, ENVIRONMENT, RESIDENT, UNKNOWN
    }

    public static boolean observed(ServerLevel level, BlockPos pos) {
        return OBSERVED.getOrDefault(level, Set.of()).contains(pos);
    }

    public static Cause cause(ServerLevel level, BlockPos pos) {
        if (ACCEPT.getOrDefault(level, Set.of()).contains(pos)) {
            return Cause.PLAYER;
        }
        if (RESIDENT.getOrDefault(level, Set.of()).contains(pos)) {
            return Cause.RESIDENT;
        }
        if (DAMAGE.getOrDefault(level, Set.of()).contains(pos)
                && OBSERVED.getOrDefault(level, Set.of()).contains(pos)) {
            return Cause.ENVIRONMENT;
        }
        return Cause.UNKNOWN;
    }

    private static void mark(Map<ServerLevel, Set<BlockPos>> changes, ServerLevel level, BlockPos pos) {
        changes.computeIfAbsent(level, ignored -> new HashSet<>()).add(pos.immutable());
    }

    public static void reconcile(MinecraftServer server) {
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
        RESIDENT.clear();
        DAMAGE.clear();
        ACCEPT.clear();
        OBSERVED.clear();

    }
}
