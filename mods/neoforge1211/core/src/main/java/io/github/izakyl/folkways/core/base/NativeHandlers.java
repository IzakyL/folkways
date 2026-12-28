package io.github.izakyl.folkways.core.base;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/** Look up a block's native resource handlers, preserving absent capabilities. */
public final class NativeHandlers {
    private NativeHandlers() {
    }

    public static IItemHandler items(ServerLevel level, BlockPos target, Direction side) {
        return level.getCapability(Capabilities.ItemHandler.BLOCK, target, side);
    }

    public static IFluidHandler fluids(ServerLevel level, BlockPos target) {
        return level.getCapability(Capabilities.FluidHandler.BLOCK, target, null);
    }

    public static IEnergyStorage energy(ServerLevel level, BlockPos target) {
        return level.getCapability(Capabilities.EnergyStorage.BLOCK, target, null);
    }
}
