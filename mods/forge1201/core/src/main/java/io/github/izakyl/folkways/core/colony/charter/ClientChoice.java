package io.github.izakyl.folkways.core.colony.charter;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, value = Dist.CLIENT)
public final class ClientChoice {
    private ClientChoice() {
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        CurrentColony.forgetOnClient();
    }
}
