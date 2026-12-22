package io.github.izakyl.folkways.vanilla.shiproom;

import com.simibubi.create.content.contraptions.pulley.PulleyBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import io.github.izakyl.folkways.core.facility.api.control.Signal.Write;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class WinchBlockEntity extends BlockEntity {
    private final Map<ResidentEntity, Vec3> standing = new HashMap<>();
    private Consumer<Write> settled;
    private boolean moving;
    private boolean raising;
    private boolean reversed;
    private int idleTicks;
    private float lastLength;

    public WinchBlockEntity(BlockPos pos, BlockState state) {
        super(ShipRoomContent.WINCH_ENTITY.get(), pos, state);
    }

    private Direction facing() {
        return getBlockState().getValue(WinchDrumBlock.FACING);
    }

    private BlockPos pulleyCell() {
        return worldPosition.relative(facing()).relative(facing().getClockWise(), 2);
    }

    private PulleyBlockEntity pulley() {
        return level.getBlockEntity(pulleyCell()) instanceof PulleyBlockEntity pulley ? pulley : null;
    }

    float length() {
        var pulley = pulley();
        return pulley == null ? 0 : pulley.offset;
    }

    String state() {
        if (moving) return raising ? "raising" : "lowering";
        return length() == 0 ? "stowed" : "down";
    }

    boolean moving() {
        return moving;
    }

    void whenStopped(Consumer<Write> settled) {
        this.settled = settled;
    }

    boolean reversed() {
        return reversed;
    }

    // The basket floor has a three-block chassis post. Its top is directly under the pulley at zero extension.
    private Vec3 world(double belowFloor) {
        BlockPos deck = pulleyCell().below(3);
        double drop = length() + belowFloor;
        return WorldSpaces.containing(level, worldPosition)
            .map(frame -> frame.toWorld(Vec3.atBottomCenterOf(frame.local(deck)).add(0, -drop, 0)))
            .orElseGet(() -> Vec3.atBottomCenterOf(deck).add(0, -drop, 0));
    }

    Vec3 floor() {
        return world(0);
    }

    List<LivingEntity> riders() {
        Vec3 feet = floor();
        // Down means let out and not on its way up: the basket rests on the ground or as near as the pulley took it.
        boolean down = length() > 0 && !(moving && raising);
        return level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(feet, 7, 5, 7),
            rider -> rider.isAlive() && !rider.isPassenger()
                && (Math.abs(rider.getY() - feet.y) <= .5 && Math.abs(rider.getX() - feet.x) < 1.5
                    && Math.abs(rider.getZ() - feet.z) < 1.5 || down && waiting(rider, feet)));
    }

    // Residents cannot path onto the floor of a contraption: one ordered up to the lowered basket, standing at its
    // edge on the ground beside it, is waiting to board it.
    private static boolean waiting(LivingEntity rider, Vec3 feet) {
        double below = feet.y - rider.getY();
        return rider instanceof ResidentEntity && rider.onGround() && below >= -.5 && below <= 2
            && Math.abs(rider.getX() - feet.x) < 3.5 && Math.abs(rider.getZ() - feet.z) < 3.5;
    }

    // Onto the floor where they stand, those waiting beside it stepped in from the edge.
    private static Vec3 stepOn(ResidentEntity resident, Vec3 feet) {
        Vec3 offset = resident.position().subtract(feet);
        offset = new Vec3(Mth.clamp(offset.x, -1.1, 1.1), 0, Mth.clamp(offset.z, -1.1, 1.1));
        resident.getNavigation().stop();
        resident.setPos(feet.add(offset));
        return offset;
    }

    /** While the basket waits lowered, residents who come up to it step aboard. */
    private void boardWaiting() {
        Vec3 feet = floor();
        for (var rider : riders()) {
            if (rider instanceof ResidentEntity resident && Math.abs(resident.getY() - feet.y) > .5) {
                stepOn(resident, feet);
            }
        }
    }

    private void carryResidents() {
        Vec3 feet = floor();
        for (var rider : riders()) {
            if (rider instanceof ResidentEntity resident && !standing.containsKey(resident)) {
                standing.put(resident, stepOn(resident, feet));
            }
        }
        standing.keySet().removeIf(body -> !body.isAlive() || body.isPassenger() || body.level() != level
            || body.position().distanceToSqr(feet) > 9);
        standing.forEach((resident, offset) -> {
            resident.getNavigation().stop();
            resident.setDeltaMovement(Vec3.ZERO);
            resident.setPos(feet.add(offset.x, 0, offset.z));
            resident.resetFallDistance();
        });
    }

    boolean start(boolean up) {
        BlockPos input = pulleyCell().relative(facing().getCounterClockWise(), 4);
        if (pulley() == null || up != (length() > 0)
            || !(level.getBlockEntity(input) instanceof KineticBlockEntity shaft) || shaft.getSpeed() == 0) {
            return false;
        }
        lastLength = length();
        idleTicks = 0;
        raising = up;
        reversed = (shaft.getSpeed() < 0) != up;
        moving = true;
        carryResidents();
        updateDrive();
        return true;
    }

    private void updateDrive() {
        setChanged();
        BlockPos copper = worldPosition.relative(facing().getCounterClockWise());
        level.updateNeighborsAt(copper, level.getBlockState(copper).getBlock());
        level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
    }

    private boolean atGround() {
        // On a ship the pulley sees only empty plot space. Check beneath the underside in world coordinates.
        // A short ray: a ray that starts inside a block reports its hit a thousandth of its length further on, so one
        // reaching down to the bottom of the world never came within the tolerance high above it.
        Vec3 bottom = world(1);
        Vec3 end = bottom.subtract(0, 1, 0);
        var hit = level.clip(new ClipContext(bottom, end, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, CollisionContext.empty()));
        return bottom.y - hit.getLocation().y <= .05;
    }

    void tick() {
        if (!moving) {
            if (level != null && !level.isClientSide() && length() > 0 && level.getGameTime() % 5 == 0) boardWaiting();
            return;
        }
        var pulley = pulley();
        if (pulley != null) {
            carryResidents();
            idleTicks = pulley.offset == lastLength ? idleTicks + 1 : 0;
            lastLength = pulley.offset;
            if (idleTicks < 20 && (raising ? pulley.offset > 0 : !atGround())) return;
        }
        standing.clear();
        moving = false;
        updateDrive();
        if (settled != null) {
            boolean arrived = pulley != null && (raising ? pulley.offset == 0 : pulley.offset > 0);
            settled.accept(arrived ? Write.WRITTEN : Write.REFUSED);
            settled = null;
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("moving", moving);
        tag.putBoolean("raising", raising);
        tag.putBoolean("reversed", reversed);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        moving = tag.getBoolean("moving");
        raising = tag.getBoolean("raising");
        reversed = tag.getBoolean("reversed");
    }
}
