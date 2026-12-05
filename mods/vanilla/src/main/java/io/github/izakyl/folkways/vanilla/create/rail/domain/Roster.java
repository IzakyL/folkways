package io.github.izakyl.folkways.vanilla.create.rail.domain;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

final class Roster {

    private static final String TAG_TRAINS = "trains";

    private final Set<UUID> trains = new LinkedHashSet<>();

    boolean holds(UUID train) {
        return trains.contains(train);
    }

    List<UUID> all() {
        return List.copyOf(trains);
    }

    boolean take(UUID train) {
        return trains.add(train);
    }

    boolean drop(UUID train) {
        return trains.remove(train);
    }

    void clear() {
        trains.clear();
    }

    static boolean hasTrains(CompoundTag tag) {
        return !tag.getList(TAG_TRAINS, net.minecraft.nbt.Tag.TAG_INT_ARRAY).isEmpty();
    }

    CompoundTag save() {
        return Writer.of().uuids(TAG_TRAINS, trains).tag();
    }

    void load(Reader reader) {
        trains.clear();
        trains.addAll(reader.requiredUuids(TAG_TRAINS));
    }
}
