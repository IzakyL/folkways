package io.github.izakyl.folkways.assistant.tool.internal;

import io.github.izakyl.folkways.assistant.AssistantMod;
import io.github.izakyl.folkways.assistant.net.ToolNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

@EventBusSubscriber(modid = AssistantMod.ID)
public final class ScriptEvents {
    private ScriptEvents() {
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ScriptHost.logout(player);
            ToolNetwork.disconnect(player);
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        ScriptHost.stopping();
    }
}
