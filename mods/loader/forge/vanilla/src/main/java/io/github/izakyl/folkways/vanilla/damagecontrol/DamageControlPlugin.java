package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.forge.net.RegisterPayloadHandlersEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class DamageControlPlugin {
    private DamageControlPlugin() {
    }

    public static void install(IEventBus bus) {
        DamageControlContent.install();
        bus.addListener(DamageControlPlugin::register);
        bus.addListener(DamageControlContent::declare);
        bus.addListener(DamageControlContent::enroll);
        bus.addListener(DamageControlPresence::enrollPanel);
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
