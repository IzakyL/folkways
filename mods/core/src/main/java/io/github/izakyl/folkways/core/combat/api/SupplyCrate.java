package io.github.izakyl.folkways.core.combat.api;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.Container;

/** A deployed supply container that can receive loot from its colony's residents. */
public interface SupplyCrate {
    Optional<Container> crate(UUID colony);
}
