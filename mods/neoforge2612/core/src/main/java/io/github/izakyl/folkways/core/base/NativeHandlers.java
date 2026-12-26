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
        var handler = level.getCapability(Capabilities.Item.BLOCK, target, side);
        return handler == null ? null : IItemHandler.of(handler);
    }

    public static IFluidHandler fluids(ServerLevel level, BlockPos target) {
        var handler = level.getCapability(Capabilities.Fluid.BLOCK, target, null);
        return handler == null ? null : IFluidHandler.of(handler);
    }

    public static IEnergyStorage energy(ServerLevel level, BlockPos target) {
        var handler = level.getCapability(Capabilities.Energy.BLOCK, target, null);
        return handler == null ? null : IEnergyStorage.of(handler);
    }
}
