package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import io.github.izakyl.folkways.core.shell.mixin.BackpackInventoryProviderAccessor;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryHandler;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider;

final class Backpacks {
    private Backpacks() {
    }

    static IBackpackWrapper of(ItemStack stack) {
        return BackpackWrapper.fromStack(stack);
    }

    static boolean disc(ResourceLocation item) {
        return BuiltInRegistries.ITEM.get(item).getDefaultInstance().has(DataComponents.JUKEBOX_PLAYABLE);
    }

    static Map<String, PlayerInventoryHandler> handlers() {
        return ((BackpackInventoryProviderAccessor) PlayerInventoryProvider.get()).folkways$handlers();
    }

    static void listen(BiConsumer<UUID, UUID> tracked, Runnable stopped) {
        NeoForge.EVENT_BUS.addListener(PlayerEvent.StartTracking.class, event -> {
            tracked.accept(event.getTarget().getUUID(), event.getEntity().getUUID());
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> stopped.run());
    }
}
