package io.github.izakyl.folkways.core.work.api;

import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.base.Ledger;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** Registered types of work that may be created through the state tree. */
public final class NodeKinds {

    public record Kind(ResourceLocation id, boolean direct, Factory factory) {
    }

    @FunctionalInterface
    public interface Factory {

        Node create(ServerLevel level, UUID id, WorldPos at, JsonObject parameters);
    }

    private static final Ledger<Kind> KINDS = new Ledger<>("work node kind", Kind::id);

    private NodeKinds() {
    }

    public static Kind register(Kind kind) {
        return KINDS.claim(kind);
    }

    public static Optional<Kind> of(ResourceLocation id) {
        return KINDS.of(id);
    }
}
