package io.github.izakyl.folkways.core.colony.charter;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.front.engine.net.CurrentColonyPacket;
import io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;

public final class PlayerChoice {
    private static final String KEY = "folkways_core:current_colony";

    private PlayerChoice() {
    }

    public static void install() {
        ServerPlayConnectionEvents.JOIN.register((connection, sender, server) ->
            CurrentColony.loggedIn(connection.player));
        ServerPlayerEvents.AFTER_RESPAWN.register((previous, player, alive) -> CurrentColony.refresh(player));
    }

    static void set(ServerPlayer player, Optional<UUID> colony) {
        var data = FolkwaysAttachments.persistent(player);
        colony.ifPresentOrElse(id -> Writer.of(data).uuid(KEY, id), () -> data.remove(KEY));
    }

    static Optional<UUID> get(ServerPlayer player) {
        return Reader.of(FolkwaysAttachments.persistent(player)).uuid(KEY);
    }

    static void send(ServerPlayer player, Optional<UUID> colony) {
        Packets.sendToPlayer(player, new CurrentColonyPacket(colony));
    }
}
