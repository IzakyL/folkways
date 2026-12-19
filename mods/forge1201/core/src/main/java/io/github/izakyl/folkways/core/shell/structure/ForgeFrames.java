package io.github.izakyl.folkways.core.shell.structure;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
public final class ForgeFrames {

    private ForgeFrames() {
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        if (OptionalIntegrations.VALKYRIEN_SKIES.enabled()) {
            event.enqueueWork(() -> WorldSpaces.install(new ValkyrienSpaces()));
        }
    }
}
