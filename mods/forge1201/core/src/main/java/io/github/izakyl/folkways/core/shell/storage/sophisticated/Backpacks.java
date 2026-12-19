package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import io.github.izakyl.folkways.core.mixin.accessor.BackpackInventoryProviderAccessor;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.RecordItem;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.p3pp3rf1y.sophisticatedbackpacks.api.CapabilityBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryHandler;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider;

final class Backpacks {
    private Backpacks() {
    }

    static IBackpackWrapper of(ItemStack stack) {
        return stack.getCapability(CapabilityBackpackWrapper.getCapabilityInstance())
            .resolve().orElseGet(() -> new BackpackWrapper(stack));
    }

    static boolean disc(ResourceLocation item) {
        return BuiltInRegistries.ITEM.get(item) instanceof RecordItem;
    }

    static Map<String, PlayerInventoryHandler> handlers() {
        return ((BackpackInventoryProviderAccessor) PlayerInventoryProvider.get()).folkways$handlers();
    }

    static void listen(BiConsumer<UUID, UUID> tracked, Runnable stopped) {
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking event) -> {
            tracked.accept(event.getTarget().getUUID(), event.getEntity().getUUID());
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> stopped.run());
    }
}
