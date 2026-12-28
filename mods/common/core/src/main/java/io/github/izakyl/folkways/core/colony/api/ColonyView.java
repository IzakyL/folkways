package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.effect.Effects;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

public interface ColonyView {

    ServerLevel level();

    ResourceKey<Level> dimension();

    // What the colony holds with a cell in this level: blocks, areas and lines.
    List<Claim> claims();

    default boolean suspended(UUID claim) {
        return false;
    }

    // The loaded block and point sites held for `owner` in this level, where the level stores them.
    Set<BlockPos> blocks(ResourceLocation owner);

    List<Resident> residents();

    Effects effectsOf(Resident resident);
}
