package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class DamageControlPlugin {
    private DamageControlPlugin() {
    }

    public static void install(IEventBus bus) {
        DamageControlContent.install();
        bus.addListener(DamageControlPlugin::register);
        bus.addListener(Declaring.class, DamageControlContent::declare);
        bus.addListener(Registering.class, DamageControlContent::enroll);
        bus.addListener(Registering.class, DamageControlPresence::enrollPanel);
        if (FMLEnvironment.dist.isClient()) {
            bus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(DamageControlScene::declare));
            bus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(DamageControlMarks::install));
        }
    }

    private static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(FolkwaysCoreMod.NETWORK_VERSION);
        registrar.playToServer(DamageControlCommand.TYPE, DamageControlCommand.CODEC,
            Packets.asPlayer(DamageControlCommand::answer));
        registrar.playToClient(DamageControlState.TYPE, DamageControlState.CODEC, (packet, context) -> {
            if (FMLEnvironment.dist.isClient()) {
                context.enqueueWork(() -> DamageControlMarks.heard(packet));
            }
        });
    }
}
