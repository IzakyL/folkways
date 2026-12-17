package io.github.izakyl.folkways.core.build.ship.client;

import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;

/**
 * The ship's mass and centre of mass as Sable will weigh it: each block's own Sable mass, at the block's middle.
 * Loaded only when Sable is, so the editor runs without it and simply tells no mass.
 */
@OnlyIn(Dist.CLIENT)
final class SableBalance {

    record Balance(double mass, Vec3 centre) {
    }

    private SableBalance() {
    }

    static Optional<Balance> of(Map<BlockPos, BlockState> cells) {
        return ModList.get().isLoaded("sable") ? Weighing.weigh(new Cells(cells), cells.keySet()) : Optional.empty();
    }

    // The ship's cells as a world of their own, which Sable reads to tell a solid block from a loose one.
    private record Cells(Map<BlockPos, BlockState> cells) implements BlockGetter {

        @Override
        public BlockEntity getBlockEntity(BlockPos at) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos at) {
            return cells.getOrDefault(at, Blocks.AIR.defaultBlockState());
        }

        @Override
        public FluidState getFluidState(BlockPos at) {
            return getBlockState(at).getFluidState();
        }

        @Override
        public int getHeight() {
            return 4096;
        }

        @Override
        public int getMinBuildHeight() {
            return -2048;
        }
    }

    // Kept apart so that Sable's classes are only touched once Sable is known to be there.
    private static final class Weighing {

        static Optional<Balance> weigh(BlockGetter world, Collection<BlockPos> cells) {
            double mass = 0;
            double x = 0;
            double y = 0;
            double z = 0;
            for (BlockPos at : cells) {
                double each = PhysicsBlockPropertyHelper.getMass(world, at, world.getBlockState(at));
                if (each > 0) {
                    mass += each;
                    x += each * (at.getX() + 0.5);
                    y += each * (at.getY() + 0.5);
                    z += each * (at.getZ() + 0.5);
                }
            }
            return mass <= 0 ? Optional.empty() : Optional.of(new Balance(mass, new Vec3(x / mass, y / mass, z / mass)));
        }
    }
}
