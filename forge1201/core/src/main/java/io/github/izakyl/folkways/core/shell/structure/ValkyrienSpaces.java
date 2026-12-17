package io.github.izakyl.folkways.core.shell.structure;

import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.api.ValkyrienSkies;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.IEntityDraggingInformationProvider;

final class ValkyrienSpaces implements WorldSpaces.Source {

    // VS2 ship IDs are 64-bit and unique across dimensions in one world.
    private static final long NAMESPACE = 0x466f6c6b56533200L;

    @Override
    public Optional<Space> frame(Level level, UUID id) {
        if (id.getMostSignificantBits() != NAMESPACE) {
            return Optional.empty();
        }
        return find(level, id.getLeastSignificantBits());
    }

    private static Optional<Space> find(Level level, long id) {
        return wrap(level, ValkyrienSkies.getShipById(level, id));
    }

    private static Optional<Space> wrap(Level level, Ship ship) {
        if (ship == null || !ship.getChunkClaimDimension().equals(ValkyrienSkies.getDimensionId(level))) {
            return Optional.empty();
        }
        return Optional.of(new Space(level, ship));
    }

    @Override
    public List<Space> frames(Level level) {
        var world = ValkyrienSkies.getShipWorld(level);
        if (world == null) {
            return List.of();
        }
        List<Space> result = new ArrayList<>();
        for (var ship : world.getLoadedShips()) {
            wrap(level, ship).ifPresent(result::add);
        }
        return List.copyOf(result);
    }

    @Override
    public Optional<Space> containing(Level level, BlockPos storage) {
        return wrap(level, ValkyrienSkies.getShipManagingBlock(level, storage));
    }

    @Override
    public Optional<Space> aboard(Entity entity) {
        var level = entity.level();
        var mounted = wrap(level, VSGameUtilsKt.getShipMountedTo(entity));
        if (mounted.isPresent()) {
            return mounted;
        }
        if (entity instanceof IEntityDraggingInformationProvider tracked) {
            var dragging = tracked.getDraggingInformation();
            Long previous = dragging.getLastShipStoodOn();
            if (previous != null && dragging.isEntityBeingDraggedByAShip()) {
                var standing = find(level, previous);
                if (standing.isPresent()) {
                    return standing;
                }
            }
        }
        // Sleeping and stationary residents may have no recent dragging information.
        Vec3 feet = entity.position().subtract(0, 0.05, 0);
        for (Ship ship : ValkyrienSkies.getShipsIntersecting(level, feet.x, feet.y, feet.z)) {
            BlockPos cell = BlockPos.containing(ValkyrienSkies.positionToShip(ship, feet));
            if (level.hasChunkAt(cell) && !level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) {
                return wrap(level, ship);
            }
        }
        return Optional.empty();
    }

    record Space(Level level, Ship ship) implements WorldSpaces.Frame {

        @Override
        public UUID id() {
            return new UUID(NAMESPACE, ship.getId());
        }

        @Override
        public BlockPos storageOrigin() {
            // A claim stays fixed even as the centre of mass moves when blocks change.
            var claim = ship.getChunkClaim();
            return new BlockPos(claim.getXMiddle() << 4, 0, claim.getZMiddle() << 4);
        }

        @Override
        public Optional<BoundingBox> bounds() {
            var box = ship.getShipAABB();
            if (box == null) {
                return Optional.empty();
            }
            return Optional.of(BoundingBox.fromCorners(
                local(new BlockPos(box.minX(), box.minY(), box.minZ())),
                local(new BlockPos(box.maxX(), box.maxY(), box.maxZ()))));
        }

        @Override
        public Vec3 toWorld(Vec3 local) {
            return ValkyrienSkies.positionToWorld(ship, local.add(Vec3.atLowerCornerOf(storageOrigin())));
        }

        @Override
        public Vec3 toLocal(Vec3 world) {
            return ValkyrienSkies.positionToShip(ship, world).subtract(Vec3.atLowerCornerOf(storageOrigin()));
        }

        @Override
        public Vec3 toWorld(Vec3 local, float partialTick) {
            return ship instanceof ClientShip drawn ? ValkyrienSkies.positionToWorld(drawn.getRenderTransform(),
                local.add(Vec3.atLowerCornerOf(storageOrigin()))) : toWorld(local);
        }

        @Override
        public Vec3 toLocal(Vec3 world, float partialTick) {
            return ship instanceof ClientShip drawn ? ValkyrienSkies.positionToShip(drawn.getRenderTransform(), world)
                .subtract(Vec3.atLowerCornerOf(storageOrigin())) : toLocal(world);
        }

        @Override
        public Vec3 angularVelocity() {
            return vector(ship.getAngularVelocity()).scale(1.0 / 20);
        }

        @Override
        public Vec3 velocity(Vec3 local) {
            Vec3 arm = toWorld(local).subtract(vector(ship.getTransform().getPositionInWorld()));
            return vector(ship.getVelocity()).scale(1.0 / 20).add(angularVelocity().cross(arm));
        }

        private static Vec3 vector(Vector3dc value) {
            return new Vec3(value.x(), value.y(), value.z());
        }
    }
}
