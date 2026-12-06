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
    /** How a structure's realm is written as text, beside a dimension's own id: {@code frame:<uuid>}. */
    String FRAME_KEY = "frame:";

    static Realm of(Level level) {
        return new Dimension(level.dimension());
    }

    static Realm of(ResourceKey<Level> dimension) {
        return new Dimension(dimension);
    }

    default boolean isDimension(ResourceKey<Level> which) {
        return this instanceof Dimension(ResourceKey<Level> id) && id.equals(which);
    }

    /** The realm as text: a dimension's id, or {@code frame:<uuid>} for a moving structure. */
    default String key() {
        return switch (this) {
            case Dimension(ResourceKey<Level> id) -> id.location().toString();
            case Frame(UUID structure) -> FRAME_KEY + structure;
        };
    }

    /** Reads {@link #key()} back; nothing for text that is not exactly one. */
    static Optional<Realm> ofKey(String key) {
        if (key.startsWith(FRAME_KEY)) {
            String id = key.substring(FRAME_KEY.length());
            try {
                UUID structure = UUID.fromString(id);
                return structure.toString().equals(id) ? Optional.of(new Frame(structure)) : Optional.empty();
            } catch (IllegalArgumentException malformed) {
                return Optional.empty();
            }
        }
        ResourceLocation id = ResourceLocation.tryParse(key);
        return id == null || !id.toString().equals(key) ? Optional.empty()
            : Optional.of(new Dimension(ResourceKey.create(Registries.DIMENSION, id)));
    }

    default CompoundTag save() {
        return switch (this) {
            case Dimension(ResourceKey<Level> id) -> Writer.of().id(TAG_DIMENSION, id.location()).tag();
            case Frame(UUID structure) -> Writer.of().uuid(TAG_FRAME, structure).tag();
        };
    }

    static Optional<Realm> load(Reader reader) {
        Optional<ResourceLocation> dimension = reader.id(TAG_DIMENSION);
        if (dimension.isPresent()) {
            return dimension.map(id -> new Dimension(ResourceKey.create(Registries.DIMENSION, id)));
        }
        return reader.uuid(TAG_FRAME).map(Frame::new);
    }
}
