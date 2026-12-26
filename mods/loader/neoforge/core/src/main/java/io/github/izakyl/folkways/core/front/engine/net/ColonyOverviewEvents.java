package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class ColonyOverviewEvents {
    private ColonyOverviewEvents() {
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel) {
            ColonyOverviews.unload();
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        ColonyOverviews.tick(event.getServer().getTickCount());
    }
}
