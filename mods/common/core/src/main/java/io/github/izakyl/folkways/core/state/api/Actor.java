package io.github.izakyl.folkways.core.state.api;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

public sealed interface Actor permits Actor.Player, Actor.Building {

    record Player(ServerPlayer player) implements Actor {
    }

    record Building(UUID id) implements Actor {
    }
}
