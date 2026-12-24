package io.github.izakyl.folkways.core.shell.lootr;

import java.util.Optional;
import java.util.function.BiFunction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Containers that hold separate loot for each player. Nothing opens them where Lootr is not supported. */
public final class PersonalLoot {
    private static BiFunction<BlockEntity, ServerPlayer, Optional<Container>> opener;

    private PersonalLoot() {
    }

    public static void install(BiFunction<BlockEntity, ServerPlayer, Optional<Container>> open) {
        opener = open;
    }

    public static boolean available() {
        return opener != null;
    }

    public static Optional<Container> open(BlockEntity entity, ServerPlayer player) {
        return opener == null ? Optional.empty() : opener.apply(entity, player);
    }
}
