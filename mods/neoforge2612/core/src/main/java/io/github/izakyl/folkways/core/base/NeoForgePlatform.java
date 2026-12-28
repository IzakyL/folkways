package io.github.izakyl.folkways.core.base;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

public final class NeoForgePlatform {
    private NeoForgePlatform() {
    }

    static boolean client() {
        return FMLEnvironment.getDist().isClient();
    }

    public static void onReload(String name, ResourceManagerReloadListener listener) {
        NeoForge.EVENT_BUS.addListener(AddServerReloadListenersEvent.class, event ->
            event.addListener(PlatformIds.of("folkways_core", name), listener));
    }

    public static void onBlockBreak(BiConsumer<ServerLevel, BlockPos> broken) {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (BreakBlockEvent event) -> {
            if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level
                    && !(event.getPlayer() instanceof FakePlayer)) {
                broken.accept(level, event.getPos());
            }
        });
    }

    public static <T> AttachmentType.Builder<Optional<T>> optionalAttachment(Codec<Optional<T>> codec) {
        return AttachmentType.<Optional<T>>builder(Optional::empty).serialize(codec.fieldOf("value"), Optional::isPresent);
    }

    /** An attachment saved while it is worth saving. */
    public static <T> AttachmentType.Builder<T> attachment(Supplier<T> fresh, MapCodec<T> codec, Predicate<T> saved) {
        return AttachmentType.builder(fresh).serialize(codec, saved);
    }

    static void sendToServer(CustomPacketPayload payload) {
        ClientPacketDistributor.sendToServer(payload);
    }
}
