package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class DamageControlPlugin {
    private DamageControlPlugin() {
    }

    public static void install(IEventBus bus) {
        DamageControlContent.install();
        PlayChannel.listen(bus, DamageControlPlugin::register);
        bus.addListener(DamageControlContent::declare);
        bus.addListener(DamageControlContent::enroll);
        bus.addListener(DamageControlPresence::enrollPanel);
        if (FMLEnvironment.dist.isClient()) {
            bus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(DamageControlScene::declare));
            bus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(DamageControlMarks::install));
        }
    }

    private static void register(PlayChannel channel) {
        channel.toServer(DamageControlCommand.TYPE, DamageControlCommand.CODEC, DamageControlCommand::answer);
        channel.toClient(DamageControlState.TYPE, DamageControlState.CODEC, packet -> DamageControlMarks.heard(packet));
    }
}
