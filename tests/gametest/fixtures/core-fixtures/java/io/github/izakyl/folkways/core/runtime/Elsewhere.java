package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

/** A loaded stone room in the Nether, level with the test's own coordinates, to send bodies to. */
public final class Elsewhere {
    private static final int Y = 100;

    public final ServerLevel level;
    private final BlockPos origin;

    public Elsewhere(GameTestHelper helper) {
        level = helper.getLevel().getServer().getLevel(Level.NETHER);
        origin = helper.absolutePos(BlockPos.ZERO).atY(Y);
        chunks(true);
        // The test server ticks as fast as it can and would outrun the chunk threads.
        long deadline = System.nanoTime() + 30_000_000_000L;
        while (!level.isPositionEntityTicking(origin) || !level.isPositionEntityTicking(origin.offset(15, 0, 15))) {
            helper.assertTrue(System.nanoTime() < deadline, "the Nether floor is loaded");
            if (!level.getChunkSource().pollTask()) {
                LockSupport.parkNanos(100_000L);
            }
        }
        // A closed room: the tests land at random coordinates, and the terrain there may hold lava or a drop.
        for (BlockPos cell : BlockPos.betweenClosed(origin.offset(-1, 0, -1), origin.offset(16, 4, 16))) {
            BlockPos at = cell.subtract(origin);
            boolean inside = at.getX() >= 0 && at.getX() < 16 && at.getZ() >= 0 && at.getZ() < 16
                && at.getY() > 0 && at.getY() < 4;
            level.setBlockAndUpdate(cell, (inside ? Blocks.AIR : Blocks.STONE).defaultBlockState());
        }
    }

    public Vec3 at(int x, int z) {
        return Vec3.atBottomCenterOf(origin.offset(x, 1, z));
    }

    /** Sends an entity through as a portal does: another object with the same UUID arrives. */
    public Entity send(Entity entity, int x, int z) {
        return entity.changeDimension(new DimensionTransition(level, at(x, z), Vec3.ZERO, 0, 0,
            DimensionTransition.DO_NOTHING));
    }

    public Optional<Body> body(UUID id) {
        return Optional.ofNullable(level.getEntity(id)).flatMap(Bodies::of);
    }

    public void close() {
        chunks(false);
    }

    private void chunks(boolean forced) {
        ChunkPos.rangeClosed(new ChunkPos(origin.offset(-2, 0, -2)), new ChunkPos(origin.offset(17, 0, 17)))
            .forEach(chunk -> {
                level.setChunkForced(chunk.x, chunk.z, forced);
                if (forced) {
                    level.getChunk(chunk.x, chunk.z);
                }
            });
    }
}
