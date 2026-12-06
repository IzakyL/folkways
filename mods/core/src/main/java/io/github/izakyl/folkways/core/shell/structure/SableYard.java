package io.github.izakyl.folkways.core.shell.structure;

import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.izakyl.folkways.core.world.api.Shipyards;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Lays empty Sable sub-levels for drawings built as ships, and holds them still with a fixed joint to the world.
 * Sable keeps no joint across a reload, so whoever moors a ship moors it again once it is loaded.
 */
public final class SableYard implements Shipyards.Yard {

    private final Map<UUID, PhysicsConstraintHandle> held = new ConcurrentHashMap<>();

    @Override
    public Optional<UUID> lay(ServerLevel level, BlockPos corner, Vec3i size, BlockPos at, BlockState keel) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return Optional.empty();
        }
        Pose3d pose = new Pose3d();
        pose.position().set(corner.getX(), corner.getY(), corner.getZ());
        ServerSubLevel ship = (ServerSubLevel) container.allocateNewSubLevel(pose);
        var plot = ship.getPlot();
        BlockPos origin = plot.getCenterBlock();
        // The drawing is set down from the plot's centre; every chunk it reaches is made ready for it.
        for (int x = origin.getX() >> 4; x <= (origin.getX() + Math.max(1, size.getX()) - 1) >> 4; x++) {
            for (int z = origin.getZ() >> 4; z <= (origin.getZ() + Math.max(1, size.getZ()) - 1) >> 4; z++) {
                ChunkPos chunk = new ChunkPos(x, z);
                if (plot.getChunk(chunk) == null) {
                    plot.newEmptyChunk(chunk);
                }
            }
        }
        // Sable lets go of a sub-level whose plot holds nothing, so the keel goes in before the first tick.
        level.setBlock(origin.offset(at), keel, Block.UPDATE_ALL);
        // The plot's centre is the ship's own (0, 0, 0): it stands at the corner the drawing was set down at,
        // turning about its centre of mass as Sable expects.
        Vector3dc mass = ship.getMassTracker().getCenterOfMass();
        Vector3d about = mass == null ? new Vector3d(origin.getX(), origin.getY(), origin.getZ()) : new Vector3d(mass);
        ship.logicalPose().rotationPoint().set(about);
        ship.logicalPose().position().set(corner.getX() + about.x - origin.getX(), corner.getY() + about.y
            - origin.getY(), corner.getZ() + about.z - origin.getZ());
        ship.updateLastPose();
        var physics = container.physicsSystem();
        physics.getPipeline().teleport(ship, ship.logicalPose().position(), ship.logicalPose().orientation());
        moor(level, ship.getUniqueId());
        return Optional.of(ship.getUniqueId());
    }

    @Override
    public boolean moor(ServerLevel level, UUID structure) {
        PhysicsConstraintHandle holding = held.get(structure);
        if (holding != null && holding.isValid()) {
            return true;
        }
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(structure) instanceof ServerSubLevel ship) || ship.isRemoved()) {
            held.remove(structure);
            return false;
        }
        var pipeline = container.physicsSystem().getPipeline();
        pipeline.resetVelocity(ship);
        BlockPos centre = ship.getPlot().getCenterBlock();
        Vector3d local = new Vector3d(centre.getX() + .5, centre.getY() + .5, centre.getZ() + .5);
        held.put(structure, pipeline.addConstraint(ship, null, new FixedConstraintConfiguration(local,
            ship.logicalPose().transformPosition(new Vector3d(local)),
            new Quaterniond(ship.logicalPose().orientation()).conjugate())));
        return true;
    }

    @Override
    public boolean reserve(ServerLevel level, UUID structure, BlockPos from, Vec3i size) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(structure) instanceof ServerSubLevel ship) || ship.isRemoved()) {
            return false;
        }
        var plot = ship.getPlot();
        for (int x = from.getX() >> 4; x <= (from.getX() + Math.max(1, size.getX()) - 1) >> 4; x++) {
            for (int z = from.getZ() >> 4; z <= (from.getZ() + Math.max(1, size.getZ()) - 1) >> 4; z++) {
                ChunkPos chunk = new ChunkPos(x, z);
                if (!plot.contains(chunk)) {
                    return false;
                }
                if (plot.getChunk(plot.toLocal(chunk)) != null || plot.getChunk(chunk) != null) {
                    continue;
                }
                try {
                    plot.newEmptyChunk(chunk);
                } catch (IllegalStateException present) {
                    // Sable already holds this chunk of the plot.
                }
            }
        }
        return true;
    }

    @Override
    public Optional<Shipyards.Mass> mass(ServerLevel level, UUID structure) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(structure) instanceof ServerSubLevel ship) || ship.isRemoved()) {
            return Optional.empty();
        }
        var tracker = ship.getMassTracker();
        Vector3dc centre = tracker.getCenterOfMass();
        BlockPos origin = ship.getPlot().getCenterBlock();
        return centre == null ? Optional.empty() : Optional.of(new Shipyards.Mass(tracker.getMass(),
            new net.minecraft.world.phys.Vec3(centre.x() - origin.getX(), centre.y() - origin.getY(),
                centre.z() - origin.getZ())));
    }

    @Override
    public void release(ServerLevel level, UUID structure) {
        PhysicsConstraintHandle holding = held.remove(structure);
        if (holding != null && holding.isValid()) {
            holding.remove();
        }
    }
}
