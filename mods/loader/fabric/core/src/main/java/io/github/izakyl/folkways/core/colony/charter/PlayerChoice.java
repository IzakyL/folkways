package io.github.izakyl.folkways.core.colony.charter;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.front.engine.net.CurrentColonyPacket;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

public final class PlayerChoice {
    private static final String KEY = "folkways_core:current_colony";

    private static Function<ServerPlayer, CompoundTag> persistent;

    private PlayerChoice() {
    }

    /** `saved` is the data Folkways keeps with a player. */
    public static void install(Function<ServerPlayer, CompoundTag> saved) {
        persistent = saved;
        ServerPlayConnectionEvents.JOIN.register((connection, sender, server) ->
            CurrentColony.loggedIn(connection.player));
        ServerPlayerEvents.AFTER_RESPAWN.register((previous, player, alive) -> CurrentColony.refresh(player));
    }

    static void set(ServerPlayer player, Optional<UUID> colony) {
        var data = persistent.apply(player);
        colony.ifPresentOrElse(id -> Writer.of(data).uuid(KEY, id), () -> data.remove(KEY));
    }

    static Optional<UUID> get(ServerPlayer player) {
        return Reader.of(persistent.apply(player)).uuid(KEY);
    }

    static void send(ServerPlayer player, Optional<UUID> colony) {
        Packets.sendToPlayer(player, new CurrentColonyPacket(colony));
    }
}
