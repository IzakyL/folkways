package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.library.LibraryCommand;
import io.github.izakyl.folkways.core.library.LoosePack;
import io.github.izakyl.folkways.core.library.Shelves;
import io.netty.util.AttributeKey;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class PatternChannel {

    private static final AttributeKey<TemplateLibraryPacket.Receiver> RECEIVER =
        AttributeKey.valueOf(PatternPackets.class, "templates");
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
        new ResourceLocation(FolkwaysCoreMod.ID, "patterns"), () -> "2", "2"::equals, "2"::equals);

    private PatternChannel() {
    }

    public static void register(IEventBus bus) {
        Shelves.register(Patterns.SHELF, Templates.SHELF, Templates.BLUEPRINTS, DistrictKinds.SHELF);
        bus.addListener(LoosePack::addPackFinder);
        MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> LibraryCommand.registerCommands(event.getDispatcher()));
        MinecraftForge.EVENT_BUS.addListener(PatternChannel::reload);
        MinecraftForge.EVENT_BUS.addListener(PatternChannel::loggedIn);
        MinecraftForge.EVENT_BUS.addListener(PatternChannel::tick);
        MinecraftForge.EVENT_BUS.addListener(PatternChannel::stop);
        CHANNEL.messageBuilder(TemplateLibraryPacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(TemplateLibraryPacket::encode)
            .decoder(TemplateLibraryPacket::decode)
            .consumerMainThread((packet, context) -> {
                var current = context.get().getNetworkManager().channel().attr(RECEIVER);
                if (current.get() == null) {
                    current.set(new TemplateLibraryPacket.Receiver());
                }
                current.get().accept(packet).ifPresent(Templates::acceptFromServer);
            })
            .add();
        CHANNEL.messageBuilder(PatternLibraryPacket.class, 1, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(PatternLibraryPacket::encode)
            .decoder(PatternLibraryPacket::decode)
            .consumerMainThread((packet, context) -> Patterns.acceptFromServer(packet.sources()))
            .add();
    }

    private static void reload(AddReloadListenerEvent event) {
        event.addListener((ResourceManagerReloadListener) resources -> {
            Patterns.reload(resources);
            DistrictKinds.reload(resources);
        });
    }

    private static void stop(ServerStoppedEvent event) {
        PatternPackets.clear();
        Shelves.forgetServer();
    }

    private static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PatternPackets.offerTo(player);
        }
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            PatternPackets.tick(event.getServer());
        }
    }

    static boolean sendTemplates(ServerPlayer player, Map<ResourceLocation, CompoundTag> files) {
        TemplateLibraryPacket.send(files, packet -> CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet));
        return true;
    }

    static void sendPatterns(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new PatternLibraryPacket(Patterns.sources()));
    }
}
