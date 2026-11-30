package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

// One thing a colony holds, and the id it was handed over under: whoever answers for that id says what it is for.
public record Claim(UUID id, ResourceLocation owner, Claimed what, Visibility visibility, Optional<UUID> parent, Optional<WorldPos> site) {

    public Claim(UUID id, ResourceLocation owner, Claimed what) {
        this(id, owner, what, Visibility.SHOWN, Optional.empty());
    }

    public Claim(UUID id, ResourceLocation owner, Claimed what, Visibility visibility, Optional<UUID> parent) {
        this(id, owner, what, visibility, parent, Optional.empty());
    }

    public Claim {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(what, "what");
        Objects.requireNonNull(visibility, "visibility");
        Objects.requireNonNull(parent, "parent");
        Objects.requireNonNull(site, "site");
    }

    public Claim moved(Claimed now) {
        return new Claim(id, owner, now, visibility, parent, site);
    }

    // Hears what its colony takes up, suspends, restores and lets go under the ids it watches.
    public interface Watch {

        default void held(Claim claim) {
        }

        default void released(Claim claim, ClaimRelease why) {
        }

        default void validityChanged(Claim claim) {
        }
    }
}
