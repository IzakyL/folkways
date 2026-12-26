package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.facility.api.control.FluidResource;
import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.facility.api.control.ResourceKind;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

final class CapabilityPorts {
    private CapabilityPorts() {
    }

    static Optional<Items> items(ServerLevel level, WorldPos pos, Direction side) {
        return Items.lookup(level, pos, side) == null ? Optional.empty() : Optional.of(new Items());
    }

    static List<Port<FluidResource>> fluids(ServerLevel level, WorldPos pos) {
        var port = new Fluid(pos);
        return port.valid(level) ? List.of(port) : List.of();
    }

    static Optional<BlockCapabilities.EnergyAccess> energy(ServerLevel level, WorldPos pos) {
        // Fabric Transfer API has no built-in energy lookup.
        return Optional.empty();
    }

    private static boolean loaded(ServerLevel level, WorldPos at) {
        return at.in(level) && level.isLoaded(at.block(level));
    }

    // Fabric providers may return a fresh wrapper on each lookup. Re-resolve before each operation.
    static final class Items {
        private static Storage<ItemVariant> lookup(ServerLevel level, WorldPos anchor, Direction side) {
            return loaded(level, anchor) ? ItemStorage.SIDED.find(level, anchor.block(level), side) : null;
        }

        boolean valid(ServerLevel level, WorldPos anchor, Direction side) {
            return lookup(level, anchor, side) != null;
        }

        ItemTransfers current(ServerLevel level, WorldPos anchor, Direction side) {
            var storage = lookup(level, anchor, side);
            return storage == null ? null : new Inventory(storage);
        }
    }

    private record Inventory(Storage<ItemVariant> storage) implements ItemTransfers {
        @Override
        public List<ItemStack> contents() {
            var contents = new ArrayList<ItemStack>();
            for (var view : storage.nonEmptyViews()) {
                int count = (int) Math.min(Integer.MAX_VALUE, view.getAmount());
                contents.add(view.getResource().toStack(count));
            }
            return List.copyOf(contents);
        }

        @Override
        public ItemStack deposit(ItemStack offered, boolean simulate) {
            return move(Port.Operation.PUT, offered, simulate);
        }

        @Override
        public ItemStack draw(ItemStack wanted, boolean simulate) {
            return move(Port.Operation.TAKE, wanted, simulate);
        }

        private ItemStack move(Port.Operation operation, ItemStack stack, boolean simulate) {
            if (stack.isEmpty()) {
                return ItemStack.EMPTY;
            }
            long count = FabricTransfers.move(storage, operation, ItemVariant.of(stack), stack.getCount(), simulate);
            return stack.copyWithCount(Math.toIntExact(count));
        }
    }

    private record Fluid(WorldPos anchor) implements Port<FluidResource> {
        private Storage<FluidVariant> lookup(ServerLevel level) {
            return loaded(level, anchor) ? FluidStorage.SIDED.find(level, anchor.block(level), null) : null;
        }

        @Override
        public ResourceKind<FluidResource> resource() {
            return FluidResource.KIND;
        }

        @Override
        public boolean valid(ServerLevel level) {
            return lookup(level) != null;
        }

        @Override
        public List<FluidResource> contents(ServerLevel level) {
            var storage = lookup(level);
            if (storage == null) {
                return List.of();
            }
            var result = new ArrayList<FluidResource>();
            for (var view : storage.nonEmptyViews()) {
                result.add(new FluidResource(view.getResource(), view.getAmount()));
            }
            return List.copyOf(result);
        }

        @Override
        public FluidResource deposit(ServerLevel level, Mob writer, FluidResource offered, boolean simulate) {
            return move(level, Operation.PUT, offered, simulate);
        }

        @Override
        public FluidResource draw(ServerLevel level, Mob writer, FluidResource wanted, boolean simulate) {
            return move(level, Operation.TAKE, wanted, simulate);
        }

        private FluidResource move(ServerLevel level, Operation operation, FluidResource stack, boolean simulate) {
            var storage = lookup(level);
            long amount = storage == null ? 0 :
                FabricTransfers.move(storage, operation, stack.variant(), stack.amount(), simulate);
            return new FluidResource(stack.variant(), amount);
        }
    }
}
