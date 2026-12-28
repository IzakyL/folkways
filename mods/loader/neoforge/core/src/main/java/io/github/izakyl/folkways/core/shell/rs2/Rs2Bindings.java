package io.github.izakyl.folkways.core.shell.rs2;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.shell.rs2.TerminalRecipes.Snapshot;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class Rs2Bindings {
    private Rs2Bindings() {
    }

    static void send(ServerPlayer player, Snapshot packet) {
        PacketDistributor.sendToPlayer(player, packet);
    }

    public static void install(IEventBus bus) {
        Rs2Integration.install();
        bus.addListener(RegisterPayloadHandlersEvent.class, event ->
            event.registrar(FolkwaysCoreMod.NETWORK_VERSION).playToClient(Snapshot.TYPE, Snapshot.CODEC,
                (packet, context) -> packet.receive(context.player())));
        bus.addListener(Declaring.class, Rs2Integration::declare);
        bus.addListener(Registering.class, Rs2NetworkService::register);
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            Tally.stopped(event.getServer());
            NetworkEvents.stopped(event.getServer());
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> NetworkEvents.tick(event.getServer()));
    }
}
