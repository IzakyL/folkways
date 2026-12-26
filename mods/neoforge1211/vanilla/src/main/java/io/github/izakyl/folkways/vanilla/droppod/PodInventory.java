package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.inventory.api.InventoryDiscovery;
import io.github.izakyl.folkways.core.inventory.api.InventoryFeedback;
import io.github.izakyl.folkways.core.inventory.api.InventoryProviders;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Index only landed entities, including those loaded again with their chunk. */
final class PodInventory implements InventoryProviders.Store {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "supply_pod");
    private static final Map<ServerLevel, Landings> LEVELS = new IdentityHashMap<>();

    private static final class Landings {
        final Map<BlockPos, List<DropPodEntity>> pods = new LinkedHashMap<>();
        final Map<UUID, Long> revisions = new HashMap<>();

        void changed(ServerLevel level, DropPodEntity pod) {
            revisions.merge(pod.owner().orElseThrow(), 1L, Long::sum);
            InventoryFeedback.store(level, WorldPos.of(level, pod.blockPosition()));
        }
    }

    static void install(IEventBus bus) {
        bus.addListener(Declaring.class, event -> InventoryProviders.register(ID, new PodInventory()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PodInventory::joined);
        NeoForge.EVENT_BUS.addListener(PodInventory::left);
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
        });
    }

    private static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && !event.isCanceled()
            && event.getEntity() instanceof DropPodEntity pod && pod.landed()) {
            landed(level, pod);
        }
    }

    static void landed(ServerLevel level, DropPodEntity pod) {
        if (pod.kind() != PodBlock.Kind.SUPPLY || pod.owner().isEmpty()) return;
        Landings landings = LEVELS.computeIfAbsent(level, ignored -> new Landings());
        landings.pods.computeIfAbsent(pod.blockPosition(), ignored -> new ArrayList<>()).add(pod);
        landings.changed(level, pod);
    }

    private static void left(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof DropPodEntity pod)) return;
        Landings landings = LEVELS.get(level);
        if (landings == null) return;
        var pods = landings.pods.get(pod.blockPosition());
        if (pods == null || !pods.remove(pod)) return;
        if (pods.isEmpty()) {
            landings.pods.remove(pod.blockPosition());
        } else if (!pods.getFirst().owner().equals(pod.owner())) {
            landings.changed(level, pods.getFirst());
        }
        landings.changed(level, pod);
    }

    @Override
    public long revision(InventoryDiscovery colony, ServerLevel level) {
        Landings landings = LEVELS.get(level);
        return landings == null ? 0 : landings.revisions.getOrDefault(colony.id(), 0L);
    }

    @Override
    public InventoryProviders.Page discover(InventoryDiscovery colony, ServerLevel level, String cursor, int limit) {
        Landings landings = LEVELS.get(level);
        if (landings == null) return new InventoryProviders.Page(List.of(), null);
        int start = cursor == null ? 0 : Integer.parseInt(cursor);
        var endpoints = landings.pods.entrySet().stream()
            .filter(entry -> entry.getValue().getFirst().crate(colony.id()).isPresent())
            .skip(start).limit(limit + 1L)
            .map(entry -> new InventoryProviders.Endpoint(ID, WorldPos.of(level, entry.getKey()))).toList();
        if (endpoints.size() <= limit) return new InventoryProviders.Page(endpoints, null);
        return new InventoryProviders.Page(endpoints.subList(0, limit), Integer.toString(start + limit));
    }

    @Override
    public Container at(ServerLevel level, BlockPos pos) {
        Landings landings = LEVELS.get(level);
        if (landings == null) return null;
        var pods = landings.pods.get(pos);
        if (pods == null) return null;
        // Repeated drops at one anchor share a port, but never mix colonies.
        var owner = pods.getFirst().owner().orElseThrow();
        Container found = null;
        for (var pod : pods) {
            if (pod.crate(owner).isEmpty()) continue;
            found = found == null ? pod.supplies() : new CompoundContainer(found, pod.supplies());
        }
        return found;
    }
}
