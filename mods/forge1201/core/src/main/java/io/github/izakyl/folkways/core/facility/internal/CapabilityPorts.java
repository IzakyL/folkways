package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.facility.api.control.FluidResource;
import io.github.izakyl.folkways.core.facility.api.control.ResourceKind;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

/** Native capability discovery and lifetime checks. */
public final class CapabilityPorts {

    private CapabilityPorts() {
    }

    static Optional<Items> items(ServerLevel level, WorldPos pos, Direction side) {
        return capability(level, pos, ForgeCapabilities.ITEM_HANDLER, side)
            .map(Items::new);
    }

    static List<Port<FluidStack>> fluids(ServerLevel level, WorldPos pos) {
        return capability(level, pos, ForgeCapabilities.FLUID_HANDLER, null)
            .<Port<FluidStack>>map(handler -> new Fluid(pos, handler)).stream().toList();
    }

    static Optional<Energy> energy(ServerLevel level, WorldPos pos) {
        return capability(level, pos, ForgeCapabilities.ENERGY, null)
            .map(Energy::new);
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

    record Items(IItemHandler handler) {
        boolean valid(ServerLevel level, WorldPos anchor, Direction side) {
            return capability(level, anchor, ForgeCapabilities.ITEM_HANDLER, side).orElse(null) == handler;
        }

        IItemHandler current(ServerLevel level, WorldPos anchor, Direction side) {
            return valid(level, anchor, side) ? handler : null;
        }
    }

    record Energy(IEnergyStorage handler) {
        boolean valid(ServerLevel level, WorldPos anchor) {
            return capability(level, anchor, ForgeCapabilities.ENERGY, null).orElse(null) == handler;
        }

        IEnergyStorage current(ServerLevel level, WorldPos anchor) {
            return valid(level, anchor) ? handler : null;
        }
    }

    record Fluid(WorldPos anchor, IFluidHandler handler) implements Port<FluidStack> {

        @Override
        public ResourceKind<FluidStack> resource() {
            return FluidResource.KIND;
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
}
