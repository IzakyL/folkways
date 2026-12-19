package io.github.izakyl.folkways.core.shell.epicfight;

import io.github.izakyl.folkways.core.shell.epicfight.client.AnimationPairingReloadGuard;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class EpicFightIntegration {
    private EpicFightIntegration() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(EpicFightWeaponAdapter::registerWeapons));
        if (FMLEnvironment.dist == Dist.CLIENT) {
            NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> AnimationPairingReloadGuard.onLoggingOut());
        }
    }
}
