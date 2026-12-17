package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.control.ControlRef;
import io.github.izakyl.folkways.core.facility.api.control.PartEndpoint;
import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.facility.api.control.ResourceKind;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.HashMap;
import java.util.Set;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Live facility controls. Keep references only and resolve the underlying port on each transfer. */
public final class Facilities {

    private static final Map<ServerLevel, Map<UUID, Installed>> LOADED = new WeakHashMap<>();

    private record Installed(UUID colony, Map<String, ControlRef> controls, boolean operatorAssignment,
            FacilityExtent owned, Set<WorldPos> attached) {
    }

    private Facilities() {
    }

    /** Returns a release handle that cannot revoke a newer projection of the same facility. */
    public static Runnable register(ServerLevel level, Colony colony, UUID facility,
            Map<String, ControlRef> controls, boolean operatorAssignment) {
        return register(level, colony, facility, controls, operatorAssignment,
            FacilityExtent.blocks(controls.values().stream().map(ControlRef::at).toList()), Set.of());
    }

    public static Runnable register(ServerLevel level, Colony colony, UUID facility,
            Map<String, ControlRef> controls, boolean operatorAssignment, FacilityExtent owned, Set<WorldPos> attached) {
        Map<UUID, Installed> loaded = LOADED.computeIfAbsent(level, ignored -> new HashMap<>());
        Installed next = new Installed(colony.id(), Map.copyOf(controls), operatorAssignment, owned, Set.copyOf(attached));
        Installed current = loaded.get(facility);
        if (current != null && !current.colony().equals(colony.id())) {
            throw new IllegalStateException("facility " + facility + " belongs to another colony");
        }
        loaded.put(facility, next);
        return () -> {
            if (loaded.get(facility) == next) {
                loaded.remove(facility);
            }
        };
    }

    public static boolean registered(ServerLevel level, UUID colony, UUID facility) {
        Installed installed = LOADED.getOrDefault(level, Map.of()).get(facility);
        return installed != null && installed.colony().equals(colony);
    }

    public static void unregister(ServerLevel level, UUID colony, UUID facility) {
        if (registered(level, colony, facility)) {
            LOADED.get(level).remove(facility);
        }
    }

    public static boolean attachedStore(ServerLevel level, BlockPos pos) {
        WorldPos at = WorldPos.of(level, pos);
        return LOADED.getOrDefault(level, Map.of()).values().stream()
            .anyMatch(installed -> installed.attached().contains(at));
    }

    public static Optional<UUID> owningStorePart(ServerLevel level, BlockPos pos) {
        WorldPos at = WorldPos.of(level, pos);
        var loaded = LOADED.getOrDefault(level, Map.of());
        for (var entry : loaded.entrySet()) {
            if (entry.getValue().owned().contains(at)) {
                return Optional.of(entry.getKey());
            }
        }
        if (loaded.isEmpty() || !level.isLoaded(pos)) {
            return Optional.empty();
        }
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            WorldPos paired = WorldPos.of(level, pos.relative(ChestBlock.getConnectedDirection(state)));
            return loaded.entrySet().stream().filter(entry -> entry.getValue().owned().contains(paired))
                .map(Map.Entry::getKey).findFirst();
        }
        return Optional.empty();
    }

    static boolean assignable(Colony colony, UUID facility) {
        return LOADED.values().stream().map(loaded -> loaded.get(facility))
            .anyMatch(installed -> installed != null && installed.colony().equals(colony.id())
                && installed.operatorAssignment());
    }

    public static Optional<Port<ItemStack>> part(ServerLevel level, PartEndpoint endpoint) {
        Installed installed = LOADED.getOrDefault(level, Map.of()).get(endpoint.facility());
        if (installed == null || !endpoint.ref().equals(installed.controls().get(endpoint.control()))) {
            return Optional.empty();
        }
        return Ports.at(level, endpoint.ref().at(), ResourceKind.ITEM, endpoint.ref().part());
    }
}
