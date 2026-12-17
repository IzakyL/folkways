package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.facility.api.control.PortIdentity;
import io.github.izakyl.folkways.core.facility.api.control.ResourceKind;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

/**
 * Ports for any block exposing Forge's item, fluid or energy block capabilities.
 */
public final class CapabilityPorts {

    static final ResourceLocation ID = new ResourceLocation("folkways_core", "capabilities");

    private CapabilityPorts() {
    }

    public static void install() {
        Ports.register(ResourceKind.ITEM, ID, Ports.CAPABILITIES, (level, pos) -> {
            List<Port<ItemStack>> ports = new ArrayList<>();
            PortIdentity identity = Ports.itemAt(level, pos).map(ItemPort::identity)
                .orElseGet(() -> PortIdentity.block(pos));
            for (Direction side : Direction.values()) {
                IItemHandler handler = capability(level, pos, ForgeCapabilities.ITEM_HANDLER, side).orElse(null);
                if (handler != null) {
                    ports.add(new Items(pos, side, handler, identity));
                }
            }
            return List.copyOf(ports);
        });
        Ports.register(ResourceKind.FLUID, ID, Ports.CAPABILITIES, (level, pos) ->
            capability(level, pos, ForgeCapabilities.FLUID_HANDLER, null)
                .<Port<FluidStack>>map(handler -> new Fluid(pos, handler)).stream().toList());
        Ports.register(ResourceKind.ENERGY, ID, Ports.CAPABILITIES, (level, pos) ->
            capability(level, pos, ForgeCapabilities.ENERGY, null)
                .<Port<Integer>>map(storage -> new Energy(pos, storage)).stream().toList());
    }

    private static <T> Optional<T> capability(ServerLevel level, WorldPos at, Capability<T> kind, Direction side) {
        if (!at.in(level)) {
            return Optional.empty();
        }
        return Optional.ofNullable(getCapability(level, kind, at.block(level), side));
    }

    @javax.annotation.Nullable
    public static <T> T getCapability(ServerLevel level, Capability<T> kind, BlockPos pos, Direction side) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        var entity = level.getBlockEntity(pos);
        return entity == null || entity.isRemoved() ? null : entity.getCapability(kind, side).orElse(null);
    }

    record Items(WorldPos anchor, Direction side, IItemHandler handler, PortIdentity identity)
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
            return capability(level, anchor, ForgeCapabilities.ITEM_HANDLER, side).orElse(null) == handler;
        }

        @Override
        public List<ItemStack> contents(ServerLevel level) {
            if (!valid(level)) {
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
        public java.util.Map<String, io.github.izakyl.folkways.core.facility.api.control.Reading> readings() {
            return java.util.Map.of("count", level -> valid(level)
                ? Optional.of(Value.of(contents(level).stream().mapToLong(ItemStack::getCount).sum()))
                : Optional.empty());
        }

        @Override
        public ItemStack deposit(ServerLevel level, Mob writer, ItemStack offered, boolean simulate) {
            if (!valid(level)) {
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
            if (!valid(level)) {
                return ItemStack.EMPTY;
            }
            int left = wanted.getCount();
            for (int slot = 0; slot < handler.getSlots() && left > 0; slot++) {
                if (ItemStack.isSameItemSameTags(handler.getStackInSlot(slot), wanted)) {
                    left -= handler.extractItem(slot, left, simulate).getCount();
                }
            }
            return wanted.copyWithCount(wanted.getCount() - left);
        }
    }

    record Fluid(WorldPos anchor, IFluidHandler handler) implements Port<FluidStack> {

        @Override
        public ResourceKind<FluidStack> resource() {
            return ResourceKind.FLUID;
        }

        @Override
        public boolean valid(ServerLevel level) {
            return capability(level, anchor, ForgeCapabilities.FLUID_HANDLER, null).orElse(null) == handler;
        }

        @Override
        public FluidStack deposit(ServerLevel level, Mob writer, FluidStack offered, boolean simulate) {
            if (offered.isEmpty() || !valid(level)) {
                return FluidStack.EMPTY;
            }
            int filled = handler.fill(offered.copy(), action(simulate));
            return filled <= 0 ? FluidStack.EMPTY : new FluidStack(offered, filled);
        }

        @Override
        public FluidStack draw(ServerLevel level, Mob writer, FluidStack wanted, boolean simulate) {
            return wanted.isEmpty() || !valid(level) ? FluidStack.EMPTY : handler.drain(wanted.copy(), action(simulate));
        }

        private static IFluidHandler.FluidAction action(boolean simulate) {
            return simulate ? IFluidHandler.FluidAction.SIMULATE : IFluidHandler.FluidAction.EXECUTE;
        }
    }

    record Energy(WorldPos anchor, IEnergyStorage storage) implements Port<Integer> {

        @Override
        public ResourceKind<Integer> resource() {
            return ResourceKind.ENERGY;
        }

        @Override
        public boolean valid(ServerLevel level) {
            return capability(level, anchor, ForgeCapabilities.ENERGY, null).orElse(null) == storage;
        }

        @Override
        public Integer deposit(ServerLevel level, Mob writer, Integer offered, boolean simulate) {
            return offered <= 0 || !valid(level) || !storage.canReceive() ? 0 : storage.receiveEnergy(offered, simulate);
        }

        @Override
        public Integer draw(ServerLevel level, Mob writer, Integer wanted, boolean simulate) {
            return wanted <= 0 || !valid(level) || !storage.canExtract() ? 0 : storage.extractEnergy(wanted, simulate);
        }
    }
}
