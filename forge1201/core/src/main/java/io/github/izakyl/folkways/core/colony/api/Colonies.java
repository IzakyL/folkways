package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

// Experimental Forge saves use a separate, per-dimension registry.
public final class Colonies extends SavedData {
    private static final int RADIUS = 64;
    private final Map<UUID, Colony> colonies = new LinkedHashMap<>();

    Colonies() {
    }

    public static Colonies get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Colonies::load, Colonies::new, "folkways_forge_colonies");
    }

    public Optional<Colony> find(UUID id) {
        return Optional.ofNullable(colonies.get(id));
    }

    static boolean inRange(BlockPos center, BlockPos pos) {
        return center.distSqr(pos) <= RADIUS * RADIUS;
    }

    public Optional<Colony> nearest(BlockPos pos) {
        return colonies.values().stream().filter(colony -> inRange(colony.center(), pos)).findFirst();
    }

    // Keep territories disjoint so founding another colony never strands a registered site.
    public Optional<Colony> found(UUID owner, BlockPos center) {
        for (Colony existing : colonies.values()) {
            if (existing.center().distSqr(center) <= 4 * RADIUS * RADIUS) {
                return Optional.empty();
            }
        }
        Colony colony = new Colony(UUID.randomUUID(), owner, center, this::setDirty);
        colonies.put(colony.id(), colony);
        setDirty();
        return Optional.of(colony);
    }

    @Override
    public CompoundTag save(CompoundTag raw) {
        return Writer.of(raw).children("colonies", colonies.values(), Colony::save).tag();
    }

    static Colonies load(CompoundTag raw) {
        Colonies registry = new Colonies();
        for (Reader entry : Reader.of(raw).requiredChildren("colonies")) {
            Colony colony = Colony.load(entry, registry::setDirty);
            registry.colonies.put(colony.id(), colony);
        }
        return registry;
    }
}
