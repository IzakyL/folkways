package io.github.izakyl.folkways.core.shell.accessories;

import io.github.izakyl.folkways.core.mixin.AccessoriesHolderAccessor;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.wispforest.accessories.api.AccessoriesAPI;
import io.wispforest.accessories.api.AccessoriesContainer;
import io.wispforest.accessories.api.slot.SlotType;
import io.wispforest.accessories.impl.AccessoriesHolderImpl;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.util.thread.EffectiveSide;
import net.minecraftforge.server.ServerLifecycleHooks;

final class AccessorySlots {
    private AccessorySlots() {
    }

    static void onReload(Consumer<MinecraftServer> reload) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(
            net.minecraftforge.eventbus.api.EventPriority.LOWEST,
            (net.minecraftforge.event.OnDatapackSyncEvent event) -> {
                if (event.getPlayer() != null) {
                    return;
                }
                reload.accept(event.getPlayerList().getServer());
            });
    }

    static Level level() {
        return EffectiveSide.get() == LogicalSide.CLIENT ? Client.level()
            : ServerLifecycleHooks.getCurrentServer() == null ? null : ServerLifecycleHooks.getCurrentServer()
                .overworld();
    }

    private static final class Client {
        static Level level() {
            return net.minecraft.client.Minecraft.getInstance().level;
        }
    }

    static boolean accepts(SlotType type, Level level, int index, ItemStack stack) {
        return AccessoriesAPI.getPredicateResults(type.validators(), level, type, index, stack);
    }

    static Map<String, AccessoriesContainer> containers(AccessoriesHolderImpl holder) {
        return ((AccessoriesHolderAccessor) holder).folkways$containers();
    }

    static void keepTypes(AccessoriesHolderImpl holder, Set<String> types) {
        containers(holder).keySet().retainAll(types);
    }

    static void sync(Body body, AccessoriesHolderImpl holder) {
        AccessoriesSync.send(body.mob(), holder);
    }
}
