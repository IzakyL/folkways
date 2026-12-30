package io.github.izakyl.folkways.core.front.api;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

public interface FrontView {

    Settings settings(ResourceLocation owner);

    /** The settings of a holding, including a block or point. */
    Optional<? extends Settings> drawn(UUID id);

    /** The zone in the level of its first cell. */
    Optional<? extends ZoneView> zone(UUID id);

    List<? extends ZoneView> zonesIn(ServerLevel level);

    Optional<? extends PathView> path(UUID id);

    List<? extends PathView> paths();

    // Lets go a zone or a path, including the settings kept for it.
    boolean erase(UUID id);

    // How much of it the colony holds: in its marked containers and in its residents' packs.
    long stocked(MinecraftServer server, ItemSpec what);
}
