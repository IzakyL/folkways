package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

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
    public static void tick(ServerTickEvent event) {
        if (event.phase == ServerTickEvent.Phase.END) {
            ColonyOverviews.tick(event.getServer().getTickCount());
        }
    }
}
