package io.github.izakyl.folkways.core.state.api;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public sealed interface Actor permits Actor.Player, Actor.Building, Actor.Structure, Actor.Extension {

    record Player(ServerPlayer player) implements Actor {
    }

    /** A blueprint hook with no persisted building behind it. */
    record Structure(WorldPos anchor) implements Actor {
    }

    /** Supplied by a server-side add-on. The id identifies the caller, never a player or a permission. */
    record Extension(ResourceLocation id, WorldPos origin) implements Actor {
        public Extension {
            Objects.requireNonNull(id);
            Objects.requireNonNull(origin);
        }
    }

    record Building(UUID id) implements Actor {
    }
}
