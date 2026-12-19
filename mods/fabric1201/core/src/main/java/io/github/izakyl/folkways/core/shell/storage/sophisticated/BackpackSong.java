package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.RecordItem;
import net.minecraft.world.phys.Vec3;
import net.p3pp3rf1y.sophisticatedcore.network.PacketHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.PlayDiscMessage;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.ServerStorageSoundHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.StopDiscPlaybackMessage;

record BackpackSong(RecordItem value) {

    static Optional<BackpackSong> of(ServerLevel level, ItemStack stack) {
        return stack.getItem() instanceof RecordItem record ? Optional.of(new BackpackSong(record)) : Optional.empty();
    }

    int ticks() {
        return value.getLengthInTicks();
    }

    void start(ServerLevel level, Vec3 position, UUID sound, int entity) {
        ServerStorageSoundHandler.startPlayingDisc(level, position, sound, entity, value.getDefaultInstance(), () -> { });
    }

    void send(ServerPlayer player, UUID sound, int entity) {
        PacketHandler.sendToClient(player, new PlayDiscMessage(sound, Item.getId(value), entity));
    }

    static void stop(ServerPlayer player, UUID sound) {
        PacketHandler.sendToClient(player, new StopDiscPlaybackMessage(sound));
    }
}
