package io.github.izakyl.folkways.core.shell.accessories;

import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.shell.GearEvents;
import io.github.izakyl.folkways.core.shell.mixin.AccessoriesHolderAccessor;
import io.wispforest.accessories.api.AccessoriesAPI;
import io.wispforest.accessories.api.AccessoriesContainer;
import io.wispforest.accessories.api.slot.SlotType;
import io.wispforest.accessories.impl.AccessoriesHolderImpl;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

final class AccessorySlots {
    private AccessorySlots() {
    }

    static Level level() {
        if (GearEvents.client()) {
            return Client.level();
        }
        var server = GameRuntime.currentServer();
        return server == null ? null : server.overworld();
    }

    private static final class Client {
        static Level level() {
            return net.minecraft.client.Minecraft.getInstance().level;
        }
    }

    static boolean accepts(SlotType type, Level level, int index, ItemStack stack) {
        return AccessoriesAPI.getPredicateResults(type.validators(), level, null, type, index, stack);
    }

    static Map<String, AccessoriesContainer> containers(AccessoriesHolderImpl holder) {
        return ((AccessoriesHolderAccessor) holder).folkways$containers();
    }

    static void keepTypes(AccessoriesHolderImpl holder, Set<String> types) {
        holder.setValidTypes(types);
    }

    static void sync(Body body, AccessoriesHolderImpl holder) {
        io.wispforest.accessories.networking.client.SyncEntireContainer.syncTo(body.mob(),
            packet -> io.wispforest.accessories.networking.AccessoriesNetworking.sendToTrackingAndSelf(body.mob(), packet));
    }
}
