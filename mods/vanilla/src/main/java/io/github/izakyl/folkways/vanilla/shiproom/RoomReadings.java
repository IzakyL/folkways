package io.github.izakyl.folkways.vanilla.shiproom;

import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.PortIdentity;
import io.github.izakyl.folkways.core.facility.api.control.Reading;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.shell.storage.CellPort;
import io.github.izakyl.folkways.core.shell.storage.NativeCells;
import io.github.izakyl.folkways.core.shell.storage.StorageTraits;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

record RoomReadings(WorldPos anchor, String part, Map<String, Reading> readings) implements Signal {
    private static final int BASE_REACH = 96;
    private static final int MAX_REACH = 192;

    static void install() {
        var cargo = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "cargo_hold");
        // Sided capability ports have no default item part. Expose the combined inventory once,
        // retaining the normal store policy for residents trying to access a vault by hand.
        Ports.registerItem(cargo, Ports.SPECIFIC, (level, cell) -> {
            if (!controller(level, cell) || !(level.getCapability(Capabilities.ItemHandler.BLOCK, cell, null)
                instanceof IItemHandlerModifiable inventory)) return Optional.empty();
            var slots = IntStream.range(0, inventory.getSlots())
                .mapToObj(slot -> NativeCells.handler(inventory, slot, 1)).toList();
            return Optional.of(new CellPort(PortIdentity.block(WorldPos.of(level, cell)), slots,
                () -> StorageTraits.PLAIN, true));
        });
        Controls.register(cargo, Controls.SPECIFIC, (level, pos) -> controller(level, pos.block(level))
            ? List.of(new RoomReadings(pos, "hold", Map.of(
                    "items", world -> total(world, pos, false),
                    "capacity", world -> total(world, pos, true)))) : List.of());
        Controls.register(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "lookout"),
            Controls.SPECIFIC, (level, pos) -> level.getBlockState(pos.block(level)).is(ShipRoomContent.SPOTTING_SCOPE.get())
                ? List.of(new RoomReadings(pos, "lookout", Map.of(
                    "reach", world -> WorldSpaces.world(world, pos).map(point -> reach(world, point))))) : List.of());
    }

    private static boolean controller(ServerLevel level, BlockPos cell) {
        return level.getBlockEntity(cell) instanceof ItemVaultBlockEntity vault && vault.isController();
    }

    private static Optional<Value> total(ServerLevel level, WorldPos pos, boolean capacity) {
        var items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos.block(level), null);
        if (items == null) return Optional.empty();
        long count = 0;
        for (int slot = 0; slot < items.getSlots(); slot++) {
            count += capacity ? items.getSlotLimit(slot) : items.getStackInSlot(slot).getCount();
        }
        return Optional.of(Value.of(count));
    }

    // Walk world cells, ignoring the ship's own plot and stopping once extra height adds no range.
    private static Value reach(ServerLevel level, Vec3 point) {
        BlockPos cell = BlockPos.containing(point);
        for (int height = 0; height < MAX_REACH - BASE_REACH; height++) {
            cell = cell.below();
            var shape = level.getBlockState(cell).getCollisionShape(level, cell);
            if (!shape.isEmpty()) return Value.of(BASE_REACH + height);
        }
        return Value.of(MAX_REACH);
    }

    @Override
    public SignalType type() {
        return SignalType.DATA;
    }

    @Override
    public boolean direct() {
        return false;
    }

    @Override
    public Write write(ServerLevel level, Mob writer, Value value) {
        return Write.REFUSED;
    }
}
