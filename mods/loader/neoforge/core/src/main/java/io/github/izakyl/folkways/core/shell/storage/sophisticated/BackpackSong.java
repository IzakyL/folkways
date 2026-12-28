package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.PlayDiscPayload;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.ServerStorageSoundHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.StopDiscPlaybackPayload;

record BackpackSong(Holder<JukeboxSong> value) {

    static Optional<BackpackSong> of(ServerLevel level, ItemStack stack) {
        var playable = stack.get(DataComponents.JUKEBOX_PLAYABLE);
        return playable == null ? Optional.empty() : playable.song().unwrap(level.registryAccess()).map(BackpackSong::new);
    }

    int ticks() {
        return value.value().lengthInTicks();
    }

    void start(ServerLevel level, Vec3 position, UUID sound, int entity) {
        ServerStorageSoundHandler.startPlayingDisc(level, position, sound, entity, value, () -> { });
    }

    void send(ServerPlayer player, UUID sound, int entity) {
        PacketDistributor.sendToPlayer(player, new PlayDiscPayload(sound, value, entity));
    }

    static void stop(ServerPlayer player, UUID sound) {
        PacketDistributor.sendToPlayer(player, new StopDiscPlaybackPayload(sound));
    }
}
