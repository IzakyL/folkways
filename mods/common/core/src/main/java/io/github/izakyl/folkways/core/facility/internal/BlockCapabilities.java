package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.facility.api.control.PortIdentity;
import io.github.izakyl.folkways.core.facility.api.control.Reading;
import io.github.izakyl.folkways.core.facility.api.control.FluidResource;
import io.github.izakyl.folkways.core.facility.api.control.ResourceKind;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.item.api.ItemStacks;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/** Shared discovery and transfer rules for block capabilities. Native handles own their lifetime checks. */
final class BlockCapabilities {
    private static final ResourceLocation ID = PlatformIds.of("folkways_core", "capabilities");

    private BlockCapabilities() {
    }

    static void install() {
        Ports.register(ResourceKind.ITEM, ID, Ports.CAPABILITIES, (level, pos) -> {
            List<Port<ItemStack>> ports = new ArrayList<>();
            PortIdentity identity = Ports.itemAt(level, pos).map(ItemPort::identity)
                .orElseGet(() -> PortIdentity.block(pos));
            for (Direction side : Direction.values()) {
                CapabilityPorts.items(level, pos, side)
                    .ifPresent(access -> ports.add(new Items(pos, side, access, identity)));
            }
            return List.copyOf(ports);
        });
        Ports.register(FluidResource.KIND, ID, Ports.CAPABILITIES, CapabilityPorts::fluids);
        Ports.register(ResourceKind.ENERGY, ID, Ports.CAPABILITIES, (level, pos) ->
            CapabilityPorts.energy(level, pos).<Port<Integer>>map(access -> new Energy(pos, access)).stream().toList());
    }

    private record Items(WorldPos anchor, Direction side, CapabilityPorts.Items access, PortIdentity identity)
            implements Port<ItemStack> {

        @Override
        public String part() {
            return Ports.part(ResourceKind.ITEM) + "/" + side.getName();
        }

        @Override
        public ResourceKind<ItemStack> resource() {
            return ResourceKind.ITEM;
        }

        @Override
        public boolean valid(ServerLevel level) {
            return access.valid(level, anchor, side);
        }

        @Override
        public List<ItemStack> contents(ServerLevel level) {
            var handler = access.current(level, anchor, side);
            if (handler == null) {
                return List.of();
            }
            List<ItemStack> stacks = new ArrayList<>();
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty()) {
                    stacks.add(stack.copy());
                }
            }
            return List.copyOf(stacks);
        }

        @Override
        public Map<String, Reading> readings() {
            return Map.of("count", level -> valid(level)
                ? Optional.of(Value.of(contents(level).stream().mapToLong(ItemStack::getCount).sum()))
                : Optional.empty());
        }

        @Override
        public ItemStack deposit(ServerLevel level, Mob writer, ItemStack offered, boolean simulate) {
            var handler = access.current(level, anchor, side);
            if (handler == null) {
                return ItemStack.EMPTY;
            }
            ItemStack left = offered.copy();
            for (int slot = 0; slot < handler.getSlots() && !left.isEmpty(); slot++) {
                left = handler.insertItem(slot, left, simulate);
            }
            return offered.copyWithCount(offered.getCount() - left.getCount());
        }

        @Override
        public ItemStack draw(ServerLevel level, Mob writer, ItemStack wanted, boolean simulate) {
            var handler = access.current(level, anchor, side);
            if (handler == null) {
                return ItemStack.EMPTY;
            }
            int left = wanted.getCount();
            for (int slot = 0; slot < handler.getSlots() && left > 0; slot++) {
                if (ItemStacks.same(handler.getStackInSlot(slot), wanted)) {
                    left -= handler.extractItem(slot, left, simulate).getCount();
                }
            }
            return wanted.copyWithCount(wanted.getCount() - left);
        }
    }

    private record Energy(WorldPos anchor, CapabilityPorts.Energy access) implements Port<Integer> {

        @Override
        public ResourceKind<Integer> resource() {
            return ResourceKind.ENERGY;
        }

        @Override
        public boolean valid(ServerLevel level) {
            return access.valid(level, anchor);
        }

        @Override
        public Integer deposit(ServerLevel level, Mob writer, Integer offered, boolean simulate) {
            if (offered <= 0) {
                return 0;
            }
            var storage = access.current(level, anchor);
            return storage == null || !storage.canReceive() ? 0 : storage.receiveEnergy(offered, simulate);
        }

        @Override
        public Integer draw(ServerLevel level, Mob writer, Integer wanted, boolean simulate) {
            if (wanted <= 0) {
                return 0;
            }
            var storage = access.current(level, anchor);
            return storage == null || !storage.canExtract() ? 0 : storage.extractEnergy(wanted, simulate);
        }
    }
}
