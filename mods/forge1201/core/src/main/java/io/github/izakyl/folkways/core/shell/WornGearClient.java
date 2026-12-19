package io.github.izakyl.folkways.core.shell;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = FolkwaysCoreMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class WornGearClient {
    private WornGearClient() {
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        WornGear.install();
    }
}
