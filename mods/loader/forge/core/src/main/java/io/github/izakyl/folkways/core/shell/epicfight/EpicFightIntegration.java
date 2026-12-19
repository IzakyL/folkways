package io.github.izakyl.folkways.core.shell.epicfight;

import io.github.izakyl.folkways.core.shell.epicfight.client.AnimationPairingReloadGuard;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class EpicFightIntegration {
    private EpicFightIntegration() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(EpicFightWeaponAdapter::registerWeapons));
        if (FMLEnvironment.dist == Dist.CLIENT) {
            MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> AnimationPairingReloadGuard.onLoggingOut());
        }
    }
}
