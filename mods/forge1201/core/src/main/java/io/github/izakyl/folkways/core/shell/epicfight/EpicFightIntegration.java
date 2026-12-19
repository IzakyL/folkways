package io.github.izakyl.folkways.core.shell.epicfight;

import io.github.izakyl.folkways.core.combat.api.Loadouts;
import io.github.izakyl.folkways.core.combat.api.Weapons;
import io.github.izakyl.folkways.core.shell.epicfight.client.AnimationPairingReloadGuard;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class EpicFightIntegration {
    public static final String ID = "folkways_core";

    private EpicFightIntegration() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(EpicFightIntegration::setup);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> AnimationPairingReloadGuard.onLoggingOut());
        }
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            ResourceLocation melee = new ResourceLocation(ID, "melee");
            Weapons.register(melee, EpicFightWeaponAdapter.INSTANCE);
            Loadouts.register(melee, EpicFightLoadoutProvider.INSTANCE);
        });
    }
}
