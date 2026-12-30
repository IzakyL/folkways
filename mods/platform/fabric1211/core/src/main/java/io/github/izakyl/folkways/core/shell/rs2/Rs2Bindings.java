package io.github.izakyl.folkways.core.shell.rs2;

import io.github.izakyl.folkways.core.shell.rs2.TerminalRecipes.Snapshot;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;

final class Rs2Bindings {
    private Rs2Bindings() {
    }

    static void send(ServerPlayer player, Snapshot packet) {
        ServerPlayNetworking.send(player, packet);
    }

    static void install() {
        PayloadTypeRegistry.playS2C().register(Snapshot.TYPE, Snapshot.CODEC);
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) {
            Client.register();
        }
    }

    private static final class Client {
        static void register() {
            ClientPlayNetworking.registerGlobalReceiver(Snapshot.TYPE, (packet, context) -> packet.receive(context.player()));
        }
    }
}
