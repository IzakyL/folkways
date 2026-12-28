package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryHandler;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider;

final class Backpacks {
    private Backpacks() {
    }

    static IBackpackWrapper of(ItemStack stack) {
        return FabricBackpack.of(stack);
    }

    static boolean disc(ResourceLocation item) {
        return FabricBackpack.disc(item);
    }

    static Map<String, PlayerInventoryHandler> handlers() {
        var handlers = new LinkedHashMap<String, PlayerInventoryHandler>();
        var provider = PlayerInventoryProvider.get();
        for (String name : List.of("main", "offhand", "armor", "accessories")) {
            provider.getPlayerInventoryHandler(name).ifPresent(handler -> handlers.put(name, handler));
        }
        return handlers;
    }

    static void worn(String handler, Body body, List<ItemStack> stacks) {
        if (handler.equals("accessories")) {
            ResidentBackpacks.accessories(body, stacks);
        }
    }

    static MobEffectInstance penalty(int levels) {
        return new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, levels - 1, false, false);
    }

    static boolean deduplicates(ItemStack stack) {
        // Fabric's backpacks have no linked storage endpoints.
        return stack.getItem() instanceof BackpackItem;
    }

    static IBackpackWrapper deduplicate(IBackpackWrapper previous, IBackpackWrapper duplicate) {
        // These ports expose the operations used by UUIDDeduplicator, but no wrapper-level helper.
        duplicate.removeContentsUUIDTag();
        duplicate.onContentsNbtUpdated();
        return previous;
    }

    static void listen(BiConsumer<UUID, UUID> tracked, Runnable stopped) {
        EntityTrackingEvents.START_TRACKING.register((target, player) ->
            tracked.accept(target.getUUID(), player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> stopped.run());
    }
}
