package io.github.izakyl.folkways.vanilla.cookery;

import io.github.izakyl.folkways.vanilla.cookery.KitchenPrefab.Appliance;
import io.github.izakyl.folkways.core.plan.api.Workshop;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.vanilla.ApproachCache;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

final class StationApproach implements AutoCloseable {
    private record ReachKey(Stances offered, List<WorldPos> points) {
    }

    private static final ThreadLocal<StationApproach> CURRENT = new ThreadLocal<>();
    private final ServerLevel level;
    private final WorldPos at;
    private final Appliance provider;
    private final BlockWatch.Handle listener;
    private final BlockWatch.Handle device;
    private BoundingBox bounds;
    private long next;
    private final Map<ReachKey, Optional<Stances>> reaching = new HashMap<>();
    private Optional<Stances> stances = Optional.empty();
    private Optional<Workshop> workshop = Optional.empty();
    private Object signature;
    private Object recipes;
    private Set<?> refused;
    private int chunks = -1;
    private boolean dirty = true;

    StationApproach(ServerLevel level, WorldPos at, Appliance provider) {
        this.level = level;
        this.at = at;
        this.provider = provider;
        bounds = provider.approachBounds(level, at);
        listener = BlockWatch.immediate(level, BlockWatch.Shape.box(bounds), ApproachCache.GEOMETRY,
            changes -> invalidate());
        device = BlockWatch.immediate(level, BlockWatch.Shape.cells(List.of(at.block(level))), Interests.ANY,
            changes -> {
                dirty = true;
                signature = null;
            });
    }

    Optional<Stances> get() {
        BoundingBox current = provider.approachBounds(level, at);
        if (current.minX() != bounds.minX() || current.maxX() != bounds.maxX()
                || current.minY() != bounds.minY() || current.maxY() != bounds.maxY()
                || current.minZ() != bounds.minZ() || current.maxZ() != bounds.maxZ()) {
            bounds = current;
            listener.reshape(BlockWatch.Shape.box(bounds));
            invalidate();
        }
        if (level.getGameTime() >= next) {
            next = level.getGameTime() + 200;
            invalidate();
        }
        int loaded = loadedChunks();
        if (loaded != chunks) {
            chunks = loaded;
            invalidate();
        }
        if (dirty) {
            dirty = false;
            stances = observe(() -> provider.stances(level, at));
        }
        return stances;
    }

    Optional<Workshop> freeze(Supplier<Optional<Workshop>> calculate) {
        Optional<Object> next = provider.freezeSignature(level, at);
        Object currentRecipes = level.getRecipeManager();
        Set<?> currentRefused = Set.copyOf(FolkwaysVanillaConfig.refusedRecipes());
        if (next.isEmpty() || signature == null || !signature.equals(next.get()) || recipes != currentRecipes
                || !currentRefused.equals(refused)) {
            signature = next.orElse(null);
            recipes = currentRecipes;
            refused = currentRefused;
            workshop = observe(calculate);
        }
        return workshop;
    }

    <T> T observe(Supplier<T> calculate) {
        StationApproach before = CURRENT.get();
        CURRENT.set(this);
        try {
            return calculate.get();
        } finally {
            if (before == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(before);
            }
        }
    }

    static Optional<Stances> reaching(ServerLevel level, Stances offered, List<WorldPos> points) {
        StationApproach current = CURRENT.get();
        if (current == null || current.level != level) {
            return KitchenStation.calculateReaching(level, offered, points);
        }
        ReachKey key = new ReachKey(offered, List.copyOf(points));
        return current.reaching.computeIfAbsent(key,
            ignored -> KitchenStation.calculateReaching(level, offered, points));
    }

    private void invalidate() {
        dirty = true;
        signature = null;
        reaching.clear();
    }

    private int loadedChunks() {
        int mask = 0;
        int bit = 1;
        for (int x = bounds.minX() >> 4; x <= bounds.maxX() >> 4; x++) {
            for (int z = bounds.minZ() >> 4; z <= bounds.maxZ() >> 4; z++) {
                if (level.hasChunk(x, z)) {
                    mask |= bit;
                }
                bit <<= 1;
            }
        }
        return mask;
    }

    @Override
    public void close() {
        listener.close();
        device.close();
    }
}
