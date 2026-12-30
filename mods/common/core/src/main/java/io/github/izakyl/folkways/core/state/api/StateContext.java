package io.github.izakyl.folkways.core.state.api;

import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public record StateContext(Colony colony, Actor actor, Scope scope) {

    public StateContext {
        Objects.requireNonNull(actor);
        Objects.requireNonNull(scope);
    }

    public static StateContext forPlayer(ServerPlayer player, Colony colony) {
        return new StateContext(colony, new Actor.Player(player), Scope.COLONY);
    }

    /**
     * Accesses the state tree without a player. The scope limits writes through StateRegistry.operation;
     * actions that need a player still require one. Never derive this context from a client request.
     */
    public static StateContext forExtension(Colony colony, ResourceLocation id, WorldPos origin, Scope scope) {
        return new StateContext(Objects.requireNonNull(colony), new Actor.Extension(id, origin), scope);
    }

    public Optional<ServerPlayer> playerActor() {
        return actor instanceof Actor.Player player ? Optional.of(player.player()) : Optional.empty();
    }

    public ServerPlayer player() {
        return playerActor().orElseThrow(() -> new IllegalArgumentException("player_required"));
    }

    public static boolean privileged(ServerPlayer player) {
        return player.hasPermissions(2) || player.getServer().isSingleplayerOwner(player.getGameProfile());
    }

    public long captureTick() {
        return playerActor().map(player -> player.serverLevel().getGameTime())
                .orElseGet(() -> server().overworld().getGameTime());
    }

    public MinecraftServer server() {
        return playerActor().map(ServerPlayer::getServer).orElseGet(GameRuntime::currentServer);
    }
}
