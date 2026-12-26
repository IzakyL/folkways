package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.build.BlueprintShelf;
import io.github.izakyl.folkways.core.front.api.Books;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.stream.Collectors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class PatternPackets {

    private static final Map<ServerPlayer, Set<ResourceLocation>> TOLD = new WeakHashMap<>();

    private PatternPackets() {
    }

    public static void offerToEveryone(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            offerTo(player);
        }
    }

    public static boolean visible(ServerPlayer player, CompoundTag file) {
        return BlueprintShelf.visible(file, player.getUUID(), colony -> Books.keeps(player, colony));
    }

    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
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
        if (PatternChannel.sendTemplates(player, files)) {
            TOLD.put(player, Set.copyOf(files.keySet()));
        }
    }

    static void offerTo(ServerPlayer player) {
        offerPieces(player, offered(player));
        PatternChannel.sendPatterns(player);
    }

    static void clear() {
        TOLD.clear();
    }
}
