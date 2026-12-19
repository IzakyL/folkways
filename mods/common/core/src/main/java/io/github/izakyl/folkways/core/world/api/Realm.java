package io.github.izakyl.folkways.core.world.api;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

public sealed interface Realm {

    record Dimension(ResourceKey<Level> id) implements Realm {

        public Dimension {
            Objects.requireNonNull(id, "id");
        }
    }

    record Frame(UUID structure) implements Realm {

        public Frame {
            Objects.requireNonNull(structure, "structure");
        }
    }

    String TAG_DIMENSION = "dim";
    String TAG_FRAME = "frame";

    static Realm of(Level level) {
        return new Dimension(level.dimension());
    }

    static Realm of(ResourceKey<Level> dimension) {
        return new Dimension(dimension);
    }

    default boolean isDimension(ResourceKey<Level> which) {
        return this instanceof Dimension dimension && dimension.id().equals(which);
    }

    default CompoundTag save() {
        if (this instanceof Dimension dimension) {
            return Writer.of().id(TAG_DIMENSION, dimension.id().location()).tag();
        }
        return Writer.of().uuid(TAG_FRAME, ((Frame) this).structure()).tag();
    }

    static Optional<Realm> load(Reader reader) {
        Optional<ResourceLocation> dimension = reader.id(TAG_DIMENSION);
        if (dimension.isPresent()) {
            return dimension.map(id -> new Dimension(ResourceKey.create(Registries.DIMENSION, id)));
        }
        return reader.uuid(TAG_FRAME).map(Frame::new);
    }
}
