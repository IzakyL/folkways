package io.github.izakyl.folkways.core.colony.charter;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class PlayerChoice {
    private static final String KEY = "folkways_core:current_colony";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
        new ResourceLocation(KEY), () -> "1", "1"::equals, "1"::equals);

    private PlayerChoice() {
    }

    public static void install() {
        CHANNEL.messageBuilder(Selection.class, 0, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((packet, buffer) -> buffer.writeOptional(packet.id(), FriendlyByteBuf::writeUUID))
            .decoder(buffer -> new Selection(buffer.readOptional(FriendlyByteBuf::readUUID)))
            .consumerMainThread((packet, context) -> CurrentColony.heard(packet.id()))
            .add();
    }

    // Forge copies this subtag when a player respawns.
    static void set(ServerPlayer player, Optional<UUID> colony) {
        CompoundTag data = player.getPersistentData();
        CompoundTag kept = data.getCompound(Player.PERSISTED_NBT_TAG);
        colony.ifPresentOrElse(id -> kept.putUUID(KEY, id), () -> kept.remove(KEY));
        data.put(Player.PERSISTED_NBT_TAG, kept);
    }

    static Optional<UUID> get(ServerPlayer player) {
        CompoundTag kept = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return kept.hasUUID(KEY) ? Optional.of(kept.getUUID(KEY)) : Optional.empty();
    }

    static void send(ServerPlayer player, Optional<UUID> colony) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Selection(colony));
    }

    private record Selection(Optional<UUID> id) {
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CurrentColony.loggedIn(player);
        }
    }

    // A respawned player is a new entity, whose client has not been told yet.
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CurrentColony.refresh(player);
        }
    }
}
