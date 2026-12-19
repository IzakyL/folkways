package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import io.github.izakyl.folkways.core.mixin.accessor.BackpackInventoryProviderAccessor;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.RecordItem;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.p3pp3rf1y.sophisticatedbackpacks.Config;
import net.p3pp3rf1y.sophisticatedbackpacks.api.CapabilityBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.UUIDDeduplicator;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryHandler;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointStackState;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageStackLifecycle;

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

    static void worn(String handler, Body body, List<ItemStack> stacks) {
        switch (handler) {
            case "curios" -> CurioBackpacks.add(body, stacks);
            case "accessories" -> ResidentBackpacks.accessories(body, stacks);
        }
    }

    static MobEffectInstance penalty(int levels) {
        return new MobEffectInstance(Config.SERVER.nerfsConfig.getEffect(), 80, levels - 1, false, false);
    }

    static boolean deduplicates(ItemStack stack) {
        return LinkedStorageStackLifecycle.classifyEndpoint(stack) != LinkedStorageEndpointStackState.ENDPOINT;
    }

    static IBackpackWrapper deduplicate(IBackpackWrapper previous, IBackpackWrapper duplicate) {
        return UUIDDeduplicator.dedupeBackpackWrappers(previous, duplicate);
    }

    static void listen(BiConsumer<UUID, UUID> tracked, Runnable stopped) {
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking event) -> {
            tracked.accept(event.getTarget().getUUID(), event.getEntity().getUUID());
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> stopped.run());
    }
}
