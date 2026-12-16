package io.github.izakyl.folkways.core.colony.internal;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.RegionalHookMetrics;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.inventory.internal.StoreWrites;
import io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class ColonyMemberWrites {

    private static final int MAX_CHANGED_CELLS = 4096;
    private static final Map<MinecraftServer, Changed> PENDING = new IdentityHashMap<>();
    private static final Map<ServerLevel, Map<BlockPos, BlockEntity>> MEMBERS = new IdentityHashMap<>();

    private ColonyMemberWrites() {
    }

    public static void blockChanged(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel serverLevel) || !serverLevel.getServer().isSameThread()) {
            return;
        }
        PENDING.computeIfAbsent(serverLevel.getServer(), ignored -> new Changed()).add(serverLevel, pos);
    }

    // Block setters can still be updating their neighbours. Reconcile sites after those writes finish,
    // with any new writes left for the next tick.
    public static void reconcile(MinecraftServer server) {
        BlockWatch.flush(server);
        ChangeCauses.reconcile(server);
        Changed changed = PENDING.remove(server);
        if (changed == null) {
            return;
        }
        List<ColonyData> colonies = List.copyOf(ColonyRegistry.get(server).colonies());
        if (colonies.isEmpty()) {
            return;
        }
        if (changed.all) {
            for (ColonyData colony : colonies) {
                colony.reconcile(server);
            }
            return;
        }
        changed.cells.forEach((level, cells) -> cells.forEach(cell -> {
            WorldPos at = WorldPos.of(level, cell);
            for (ColonyData colony : colonies) {
                colony.claims().reconcile(server, at);
                colony.inventory().changed(Stash.at(at));
            }
        }));
    }

    public static void forgetServer() {
        PENDING.clear();
        MEMBERS.clear();
    }

    private static final class Changed {
        private final Map<ServerLevel, Set<BlockPos>> cells = new LinkedHashMap<>();
        private int count;
        private boolean all;

        private void add(ServerLevel level, BlockPos cell) {
            if (all) {
                return;
            }
            if (cells.computeIfAbsent(level, ignored -> new LinkedHashSet<>()).add(cell.immutable())) {
                count++;
            }
            // Large edits and world generation need only one pass over the holdings, not an unbounded list
            // of every block they wrote. Ordinary writes need no registry lookup inside the block setter.
            if (count >= MAX_CHANGED_CELLS) {
                all = true;
                cells.clear();
            }
        }
    }

    private static long lookupAttempts;

    static long lookupAttempts() {
        return lookupAttempts;
    }

    /** Called on load/placement and attachment changes, not on the ordinary write path. */
    public static void trackMember(BlockEntity entity) {
        if (!(entity.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            return;
        }
        if (!entity.isRemoved() && entity.hasAttachments() && entity.hasData(FolkwaysAttachments.COLONY_MEMBER)) {
            MEMBERS.computeIfAbsent(level, ignored -> new LinkedHashMap<>()).put(entity.getBlockPos(), entity);
        } else {
            forgetMember(entity);
        }
    }

    public static void forgetMember(BlockEntity entity) {
        if (!(entity.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            return;
        }
        var members = MEMBERS.get(level);
        if (members != null) {
            members.remove(entity.getBlockPos(), entity);
            if (members.isEmpty()) {
                MEMBERS.remove(level);
            }
        }
    }

    public static void observe(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel serverLevel) || !serverLevel.getServer().isSameThread()) {
            return;
        }
        StoreWrites.changed(serverLevel, pos);
        var members = MEMBERS.get(serverLevel);
        BlockEntity blockEntity = members == null ? null : members.get(pos);
        if (blockEntity == null) {
            return;
        }
        if (!blockEntity.hasData(FolkwaysAttachments.COLONY_MEMBER)) {
            forgetMember(blockEntity);
            return;
        }
        lookupAttempts++;
        RegionalHookMetrics.colonyLookup(serverLevel, pos);
        ColonyRegistry registry = ColonyRegistry.get(serverLevel.getServer());
        if (ColonyMembership.owner(blockEntity).filter(registry::isRazed).isPresent()) {
            // NeoForge's removeData calls setChanged before removing the attachment.
            forgetMember(blockEntity);
            ColonyMembership.leave(blockEntity);
        }
    }
}
