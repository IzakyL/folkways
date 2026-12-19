package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.facility.api.control.FluidResource;
import io.github.izakyl.folkways.core.facility.api.control.ResourceKind;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/** Native capability discovery and lifetime checks. */
final class CapabilityPorts {

    private CapabilityPorts() {
    }

    static Optional<Items> items(ServerLevel level, WorldPos pos, Direction side) {
        return Optional.ofNullable(level.getCapability(Capabilities.ItemHandler.BLOCK, pos.block(level), side))
            .map(Items::new);
    }

    static List<Port<FluidStack>> fluids(ServerLevel level, WorldPos pos) {
        return Optional.ofNullable(level.getCapability(Capabilities.FluidHandler.BLOCK, pos.block(level), null))
            .<Port<FluidStack>>map(handler -> new Fluid(pos, handler)).stream().toList();
    }

    static Optional<Energy> energy(ServerLevel level, WorldPos pos) {
        return Optional.ofNullable(level.getCapability(Capabilities.EnergyStorage.BLOCK, pos.block(level), null))
            .map(Energy::new);
    }

    private static boolean loaded(ServerLevel level, WorldPos at) {
        return at.in(level) && level.isLoaded(at.block(level));
    }

    record Items(IItemHandler handler) {
        boolean valid(ServerLevel level, WorldPos anchor, Direction side) {
            return loaded(level, anchor);
        }

        IItemHandler current(ServerLevel level, WorldPos anchor, Direction side) {
            return handler;
        }
    }

    record Energy(IEnergyStorage handler) {
        boolean valid(ServerLevel level, WorldPos anchor) {
            return loaded(level, anchor);
        }

        IEnergyStorage current(ServerLevel level, WorldPos anchor) {
            return handler;
        }
    }

    record Fluid(WorldPos anchor, IFluidHandler handler) implements Port<FluidStack> {

        @Override
        public ResourceKind<FluidStack> resource() {
            return FluidResource.KIND;
        }

        @Override
        public boolean valid(ServerLevel level) {
            return loaded(level, anchor);
        }

        @Override
        public FluidStack deposit(ServerLevel level, Mob writer, FluidStack offered, boolean simulate) {
            if (offered.isEmpty()) {
                return FluidStack.EMPTY;
            }
            int filled = handler.fill(offered.copy(), action(simulate));
            return filled <= 0 ? FluidStack.EMPTY : offered.copyWithAmount(filled);
        }

        @Override
        public FluidStack draw(ServerLevel level, Mob writer, FluidStack wanted, boolean simulate) {
            return wanted.isEmpty() ? FluidStack.EMPTY : handler.drain(wanted.copy(), action(simulate));
        }

        private static IFluidHandler.FluidAction action(boolean simulate) {
            return simulate ? IFluidHandler.FluidAction.SIMULATE : IFluidHandler.FluidAction.EXECUTE;
        }
    }
}
