package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.phys.Vec3;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.PlayDiscPayload;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.ServerStorageSoundHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.StopDiscPlaybackPayload;

record BackpackSong(ItemStack disc, Holder<JukeboxSong> value) {

    static Optional<BackpackSong> of(ServerLevel level, ItemStack stack) {
        var playable = stack.get(DataComponents.JUKEBOX_PLAYABLE);
        return playable == null ? Optional.empty() : playable.song().unwrap(level.registryAccess())
            .map(value -> new BackpackSong(stack.copy(), value));
    }

    // Re-reading the same discs produces fresh stack copies, not a new playlist.
    @Override
    public boolean equals(Object other) {
        return other instanceof BackpackSong song && value.equals(song.value)
            && ItemStack.isSameItemSameComponents(disc, song.disc);
    }

    @Override
    public int hashCode() {
        return 31 * value.hashCode() + ItemStack.hashItemAndComponents(disc);
    }

    int ticks() {
        return value.value().lengthInTicks();
    }

    void start(ServerLevel level, Vec3 position, UUID sound, int entity) {
        ServerStorageSoundHandler.startPlayingDisc(level, position, sound, entity, disc, value, () -> { });
    }

    void send(ServerPlayer player, UUID sound, int entity) {
        ServerPlayNetworking.send(player, new PlayDiscPayload(sound, disc, value, entity));
    }

    static void stop(ServerPlayer player, UUID sound) {
        ServerPlayNetworking.send(player, new StopDiscPlaybackPayload(sound));
    }
}
