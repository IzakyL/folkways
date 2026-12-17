package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.BlueprintShelf;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.front.api.Books;
import java.util.WeakHashMap;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class PatternPackets {

    private static final Map<ServerPlayer, Set<ResourceLocation>> TOLD = new WeakHashMap<>();

    // A separate client snapshot keeps editor changes out of the integrated server's registry.
    private static volatile Map<ResourceLocation, String> districts = Map.of();

    public static Map<ResourceLocation, String> districts() {
        return districts;
    }

    private PatternPackets() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(FolkwaysCoreMod.NETWORK_VERSION)
            .playToClient(TemplateLibraryPacket.TYPE, TemplateLibraryPacket.STREAM_CODEC,
                PatternPackets::handlePieces)
            .playToClient(PatternLibraryPacket.TYPE, PatternLibraryPacket.STREAM_CODEC,
                PatternPackets::handleLibrary);
    }

    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            offerTo(player);
        }
    }

    public static void offerToEveryone(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            offerTo(player);
        }
    }

    public static boolean visible(ServerPlayer player, CompoundTag file) {
        return BlueprintShelf.visible(file, player.getUUID(), colony -> Books.keeps(player, colony));
    }

    public static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0) {
            return;
        }
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Map<ResourceLocation, CompoundTag> files = offered(player);
            if (!files.keySet().equals(TOLD.get(player))) {
                offerPieces(player, files);
            }
        }
    }

    private static Map<ResourceLocation, CompoundTag> offered(ServerPlayer player) {
        return Templates.files().entrySet().stream()
            .filter(entry -> !Templates.isBlueprint(entry.getKey()) || visible(player, entry.getValue()))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static void offerPieces(ServerPlayer player, Map<ResourceLocation, CompoundTag> files) {
        if (player.connection.hasChannel(TemplateLibraryPacket.TYPE)) {
            PacketDistributor.sendToPlayer(player, new TemplateLibraryPacket(files));
            TOLD.put(player, Set.copyOf(files.keySet()));
        }
    }

    private static void offerTo(ServerPlayer player) {
        offerPieces(player, offered(player));
        if (player.connection.hasChannel(PatternLibraryPacket.TYPE)) {
            PacketDistributor.sendToPlayer(player, new PatternLibraryPacket(Patterns.sources(),
                PatternLibraryPacket.sendable(DistrictKinds.sources(), com.mojang.logging.LogUtils.getLogger())));
        }
        io.github.izakyl.folkways.core.build.ShipEditorPackets.offerStyles(player);
    }

    private static void handlePieces(TemplateLibraryPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> Templates.acceptFromServer(packet.files()));
    }

    private static void handleLibrary(PatternLibraryPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            districts = packet.districts();
            Patterns.acceptFromServer(packet.sources());
        });
    }
}
