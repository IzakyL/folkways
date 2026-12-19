package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.inventory.api.InventoryChanged;
import io.github.izakyl.folkways.core.inventory.api.InventoryFeedback;
import io.github.izakyl.folkways.core.item.api.ItemDrops;
import io.github.izakyl.folkways.core.work.support.BreakingProgress;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class InventoryEvents {

    private InventoryEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void joining(EntityJoinLevelEvent event) {
        if (ItemDrops.intercept(event.getLevel(), event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void removed(EntityLeaveLevelEvent event) {
        BreakingProgress.clear(event.getEntity());
    }

    @SubscribeEvent
    public static void equipped(LivingEquipmentChangeEvent event) {
        InventoryFeedback.resident(event.getEntity());
    }

    @SubscribeEvent
    public static void store(InventoryChanged.Store event) {
        InventoryUpdates.store(event);
    }

    @SubscribeEvent
    public static void resident(InventoryChanged.Resident event) {
        InventoryUpdates.resident(event);
    }

    @SubscribeEvent
    public static void loaded(ChunkEvent.Load event) {
        chunk(event, true);
    }

    @SubscribeEvent
    public static void unloaded(ChunkEvent.Unload event) {
        chunk(event, false);
    }

    private static void chunk(ChunkEvent event, boolean loaded) {
        if (event.getLevel() instanceof ServerLevel level) {
            InventoryUpdates.chunk(level, event.getChunk().getPos(), loaded);
        }
    }
}
