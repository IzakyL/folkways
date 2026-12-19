package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

record BookSync(List<Component> pages) implements FabricPacket {
    private static final int MAX_PAGES = 100;
    private static PacketType<BookSync> type;

    static void register() {
        type = PacketType.create(PlatformIds.of("folkways_core", "colony_book"), buffer -> {
            int count = buffer.readVarInt();
            if (count < 1 || count > MAX_PAGES) {
                throw new IllegalArgumentException("Invalid colony book page count " + count);
            }
            var pages = new ArrayList<Component>(count);
            for (int i = 0; i < count; i++) {
                pages.add(buffer.readComponent());
            }
            return new BookSync(pages);
        });
    }

    static void send(ServerPlayer player, List<Component> pages) {
        if (!pages.isEmpty() && ServerPlayNetworking.canSend(player, type)) {
            int count = Math.min(pages.size(), MAX_PAGES);
            ServerPlayNetworking.send(player, new BookSync(List.copyOf(pages.subList(0, count))));
        }
    }

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeVarInt(pages.size());
        pages.forEach(buffer::writeComponent);
    }

    @Override
    public PacketType<BookSync> getType() {
        return type;
    }

    @Environment(EnvType.CLIENT)
    static void registerClient() {
        Client.register();
    }

    // Keep screen classes out of the dedicated server verifier's class graph.
    @Environment(EnvType.CLIENT)
    private static final class Client {
        static void register() {
            ClientPlayNetworking.registerGlobalReceiver(type, (packet, player, sender) -> {
                // Fabric's typed packet handlers already execute on the game thread.
                Minecraft.getInstance().setScreen(new BookViewScreen(new BookViewScreen.BookAccess() {
                    @Override
                    public int getPageCount() {
                        return packet.pages.size();
                    }

                    @Override
                    public Component getPageRaw(int index) {
                        return packet.pages.get(index);
                    }
                }));
            });
        }
    }
}
