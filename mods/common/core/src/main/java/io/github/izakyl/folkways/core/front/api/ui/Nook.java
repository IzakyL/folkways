package io.github.izakyl.folkways.core.front.api.ui;

import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;

public interface Nook {

    int width();

    Optional<Body> subject();

    CompoundTag kept();

    void keep(CompoundTag kept);

    /** Has something about the resident shown changed, once the player saves. */
    void propose(Proposal proposal);

    /** What the resident is to have for a proposal's key while that waits, if one does. */
    Optional<CompoundTag> proposed(String key);
}
