package io.github.izakyl.folkways.core.work.support.walk;

import io.github.izakyl.folkways.core.resident.api.Breathable;
import io.github.izakyl.folkways.core.resident.api.Searches;
import io.github.izakyl.folkways.core.world.api.ClimbableBlocks;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.Keepouts;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// Keep Minecraft's path types throughout the search. The two versions name the enum and supply
// the block lookup context differently.
abstract class ResidentWalkNodes<C, T> extends WalkNodeEvaluator {
    record Types<T>(T blocked, T fire, T fence, T closedDoor, T trapdoor, T open, T walkable, T danger) {
    }

    private final Types<T> types;

    abstract C context();

    abstract BlockGetter blocks(C context);

    abstract BlockState state(C context, BlockPos pos);

    @Nullable
    abstract Node climbNode(int x, int y, int z);

    // How high a body steps without a jump.
    private static final double STEP = 0.6D;
    // Leave time for slow swimming, a turn at the end and the final climb out.
    private static final int MOST_SUBMERGED_STEPS = 8;

    private final BlockPos.MutableBlockPos probePos = new BlockPos.MutableBlockPos();
    @Nullable
    private BlockPos start;
    private boolean outOfBounds;
    @Nullable
    private Block escapeFloor;
    private Keepouts.Keepout escapeWalls;
    private List<AABB> entityObstacles = List.of();

    ResidentWalkNodes(@Nullable BlockPos start, Types<T> types) {
        this.types = types;
        this.start = start;
    }

    void startingAt(@Nullable BlockPos cell) {
        start = cell;
    }

    void avoidingEntities(List<AABB> bounds) {
        entityObstacles = bounds;
    }

    // Someone already standing where nobody should may still walk out of it.
    @Override
    public void prepare(PathNavigationRegion region, Mob mob) {
        super.prepare(region, mob);
        BlockPos feet = start != null ? start : mob.blockPosition();
        BlockPos floor = feet.below();
        BlockState support = region.getBlockState(floor);
        escapeFloor = Footing.forbidsStandingAbove(mob.level(), floor, support) ? support.getBlock() : null;
        outOfBounds = Keepouts.forbidden(mob.level(), region, feet.getX(), feet.getY(), feet.getZ());
        escapeWalls = outOfBounds ? Keepouts.blockingEscapeFrom(mob.level(), region, feet) : null;
    }

    // Off the ground, vanilla starts a path on the floor under the mob, through anything it could walk through: for
    // a resident on a ladder, or just over its top, that is the foot of the shaft, and it would walk away from there
    // while it hung at the top. One in a climbable, or over one, starts where its feet are.
    @Override
    public Node getStart() {
        if (start != null) {
            return getStartNode(floatingStart(start));
        }
        BlockPos feet = mob.blockPosition();
        if (!mob.onGround() && (isClimbable(context(), feet.getX(), feet.getY(), feet.getZ())
                || isClimbable(context(), feet.getX(), feet.getY() - 1, feet.getZ()))) {
            return getStartNode(feet);
        }
        return super.getStart();
    }

    // A graph search can start anywhere, including deep water away from the sizing mob. Like vanilla's live
    // navigation, a floating walker begins in the top water cell, where its float goal can bring it to the bank.
    private BlockPos floatingStart(BlockPos feet) {
        if (!canFloat()) {
            return feet;
        }
        BlockPos.MutableBlockPos cell = feet.mutable();
        BlockState state = state(context(), cell);
        while (cell.getY() < blocks(context()).getMaxBuildHeight()
                && (state.is(Blocks.WATER) || state.getFluidState() == Fluids.WATER.getSource(false))) {
            cell.move(Direction.UP);
            state = state(context(), cell);
        }
        return cell.getY() == feet.getY() ? feet : cell.below();
    }

    final boolean blocked(C context, int x, int y, int z) {
        if (!entityObstacles.isEmpty()) {
            AABB standing = mob.getDimensions(mob.getPose()).makeBoundingBox(new Vec3(x + .5, y, z + .5));
            for (AABB obstacle : entityObstacles) {
                if (standing.intersects(obstacle)) {
                    return true;
                }
            }
        }
        if (state(context, probePos.set(x, y, z)).is(Blocks.BARRIER)
                || state(context, probePos.set(x, y - 1, z)).is(Blocks.BARRIER)) {
            return true;
        }
        return mob != null && (outOfBounds ? escapeWalls.forbids(mob.level(), x, y, z)
            : Keepouts.forbidden(mob.level(), blocks(context), x, y, z));
    }

    // Vanilla only penalizes burning cells. A resident may walk through one only if immune to fire.
    final T adjust(C context, T type, int x, int y, int z) {
        if (type == types.fire() && mob != null && !mob.fireImmune()) {
            return types.blocked();
        }
        if (type == types.fence() && isShutGate(state(context, probePos.set(x, y, z)))) {
            return types.closedDoor();
        }
        if (type == types.trapdoor() && isShutOverhead(state(context, probePos.set(x, y, z)))) {
            return types.blocked();
        }
        // A top nobody stands on leaves air above it, not a floor or a wall at someone's head.
        BlockState state = state(context, probePos.set(x, y, z));
        if ((type == types.open() || type == types.walkable() || state.isAir())
                && !Footing.forbidsStandingAbove(state)) {
            BlockState support = state(context, probePos.set(x, y - 1, z));
            // Allow a way off a broad tabletop without opening up other forbidden surfaces.
            if (support.getBlock() != escapeFloor
                    && Footing.forbidsStandingAbove(mob == null ? blocks(context) : mob.level(), probePos, support)) {
                return types.open();
            }
        }
        if ((type == types.walkable() || type == types.open()) && isPortalMouth(context, x, y, z)) {
            return types.danger();
        }
        if (type == types.open() && (isClimbable(context, x, y, z) || restsOnAScaffold(context, x, y, z))) {
            return types.walkable();
        }
        if ((type == types.open() || type == types.walkable()) && isSolidInside(context, x, y, z)) {
            return types.blocked();
        }
        if (type == types.open() && (isSolidInside(context, x, y - 1, z) || topsAClimb(context, x, y - 1, z))) {
            return types.walkable();
        }
        return type;
    }

    // A climb is walked in, so it never counts as solid inside; one with a floor of its own still holds up whoever
    // climbs out on top of it, as the ways (Footing) have it. A stepladder against a barrel is climbed to its top
    // step, and the barrel's lid is a step up from there.
    private boolean topsAClimb(C context, int x, int y, int z) {
        BlockState state = state(context, probePos.set(x, y, z));
        if (!ClimbableBlocks.isClimbable(state) || ClimbableBlocks.offersFloor(state)) {
            return false;
        }
        VoxelShape shape = state.getCollisionShape(blocks(context), probePos);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) > STEP;
    }

    // Vanilla walks through any block that is not a full cube unless the block says otherwise, and every vanilla
    // block that matters says so. A modded machine a pixel short of the cube on each side does not: a resident
    // pathed into it and stood against it for good, and nobody pathed onto it. A cell too tall to step into is
    // shut, and stands as a floor under the cell above, as the ways (Footing) always had it.
    private boolean isSolidInside(C context, int x, int y, int z) {
        BlockState state = state(context, probePos.set(x, y, z));
        if (state.isAir() || ClimbableBlocks.isClimbable(state) || ClimbableBlocks.offersFloor(state)) {
            return false;
        }
        VoxelShape shape = state.getCollisionShape(blocks(context), probePos);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) > STEP;
    }

    // A body holding a climbable block stands on it as on a ladder's rung. Vanilla reads the floor off collision
    // shapes, so a ladder's thin plate is a floor but a vine is none, and stepping off the top of a vine onto the
    // ledge it hangs from looked like a jump of two.
    @Override
    protected double getFloorLevel(BlockPos pos) {
        double floor = super.getFloorLevel(pos);
        boolean held = isClimbable(context(), pos.getX(), pos.getY() - 1, pos.getZ());
        return held ? Math.max(floor, pos.getY()) : floor;
    }

    private boolean isPortalMouth(C context, int x, int y, int z) {
        return state(context, probePos.set(x, y, z)).is(Blocks.NETHER_PORTAL);
    }

    // Vanilla walks through any trapdoor's cell, as it would over a shut one laid low; one shut in the top half of
    // the cell is a lid at head height that nobody walks under, and a resident pathing through it stood against it
    // for good. The ways (Footing) never counted the cell passable.
    private static boolean isShutOverhead(BlockState state) {
        return state.getBlock() instanceof TrapDoorBlock && !state.getValue(TrapDoorBlock.OPEN)
            && state.getValue(TrapDoorBlock.HALF) == Half.TOP;
    }

    private static boolean isShutGate(BlockState state) {
        return state.getBlock() instanceof FenceGateBlock && !state.getValue(FenceGateBlock.OPEN);
    }

    @Override
    public int getNeighbors(Node[] neighbors, Node node) {
        Searches.expanded();
        int count = super.getNeighbors(neighbors, node);
        count = keepOpenSides(neighbors, count, node);
        if (inColumn(node)) {
            count = append(neighbors, count, climbNode(node.x, node.y + 1, node.z), node);
            count = append(neighbors, count, climbNode(node.x, node.y - 1, node.z), node);
        }
        count = keepBreathableRoutes(neighbors, count, node);
        // A misplaced resident may leave the forbidden area it starts in. Once outside,
        // its route cannot enter that area again or use another keepout as a shortcut.
        boolean outside = outOfBounds && !forbidden(node);
        boolean offFloor = escapeFloor != null && !onEscapeFloor(node);
        if (outside || offFloor) {
            int kept = 0;
            for (int i = 0; i < count; i++) {
                Node next = neighbors[i];
                if ((outside && forbidden(next)) || (offFloor && onEscapeFloor(next))) {
                    continue;
                }
                if (outside && node.x != next.x && node.z != next.z
                        && (Keepouts.forbidden(mob.level(), blocks(context()), next.x, node.y, node.z)
                            || Keepouts.forbidden(mob.level(), blocks(context()), node.x, node.y, next.z))) continue;
                neighbors[kept++] = next;
            }
            count = kept;
        }
        return count;
    }

    private int keepBreathableRoutes(Node[] neighbors, int count, Node from) {
        // Section surveys supply isolated Targets, not path histories; their cached edges stay body-independent.
        if (from.cameFrom == null) {
            return count;
        }
        int eyeY = from.y + (int) mob.getEyeHeight();
        if (state(context(), probePos.set(from.x, eyeY, from.z)).getFluidState().isEmpty()
                || Breathable.canStay(mob, blocks(context()), new BlockPos(from.x, from.y, from.z))) {
            return count;
        }
        int submerged = 0;
        for (Node at = from; at != null && submerged < MOST_SUBMERGED_STEPS; at = at.cameFrom) {
            if (Breathable.canStay(mob, blocks(context()), new BlockPos(at.x, at.y, at.z))) {
                break;
            }
            submerged++;
        }
        if (submerged < MOST_SUBMERGED_STEPS) {
            return count;
        }
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Node next = neighbors[i];
            if (Breathable.canStay(mob, blocks(context()), new BlockPos(next.x, next.y, next.z))) {
                neighbors[kept++] = next;
            }
        }
        return kept;
    }

    // A climb is walked into from beside it, but only through a side that is open at the feet. A ladder's plate
    // leaves three, and scaffolding is walked through on every side; a stepladder is stepped only on its low side and stands a block high on the others, where a body
    // sent to its middle pushed against the step above for good.
    private int keepOpenSides(Node[] neighbors, int count, Node from) {
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Node next = neighbors[i];
            if (sidesOpen(next, from) && sidesOpen(from, next)) {
                neighbors[kept++] = next;
            }
        }
        return kept;
    }

    private boolean sidesOpen(Node cell, Node toward) {
        if ((cell.x == toward.x && cell.z == toward.z) || !isClimbable(context(), cell.x, cell.y, cell.z)) {
            return true;
        }
        int dx = Integer.signum(toward.x - cell.x);
        int dz = Integer.signum(toward.z - cell.z);
        return (dx == 0 || openAtFeet(cell, dx > 0 ? Direction.EAST : Direction.WEST))
            && (dz == 0 || openAtFeet(cell, dz > 0 ? Direction.SOUTH : Direction.NORTH));
    }

    // The face of the cell a body steps through: a sliver of the cell along that face, the body's width across it.
    private boolean openAtFeet(Node cell, Direction side) {
        BlockState state = state(context(), probePos.set(cell.x, cell.y, cell.z));
        if (ClimbableBlocks.offersFloor(state)) {
            return true;
        }
        VoxelShape shape = state.getCollisionShape(blocks(context()), probePos);
        if (shape.isEmpty()) {
            return true;
        }
        double half = mob.getBbWidth() / 2.0D;
        double lo = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 15.0D / 16.0D : 0.0D;
        VoxelShape face = side.getAxis() == Direction.Axis.X
            ? Shapes.box(lo, 0.0D, 0.5D - half, lo + 1.0D / 16.0D, 1.0D, 0.5D + half)
            : Shapes.box(0.5D - half, 0.0D, lo, 0.5D + half, 1.0D, lo + 1.0D / 16.0D);
        VoxelShape met = Shapes.join(shape, face, BooleanOp.AND);
        return met.isEmpty() || met.max(Direction.Axis.Y) <= STEP;
    }

    private boolean onEscapeFloor(Node node) {
        BlockPos floor = probePos.set(node.x, node.y - 1, node.z);
        BlockState support = state(context(), floor);
        return support.getBlock() == escapeFloor && Footing.forbidsStandingAbove(mob.level(), floor, support);
    }

    private boolean forbidden(Node node) {
        return Keepouts.forbidden(mob.level(), blocks(context()), node.x, node.y, node.z);
    }

    private int append(Node[] neighbors, int count, @Nullable Node candidate, Node from) {
        if (count >= neighbors.length || !isNeighborValid(candidate, from)) {
            return count;
        }
        neighbors[count] = candidate;
        return count + 1;
    }

    private boolean inColumn(Node node) {
        return isClimbable(context(), node.x, node.y, node.z)
            || isClimbable(context(), node.x, node.y - 1, node.z)
            || isClimbable(context(), node.x, node.y + 1, node.z);
    }

    private boolean isClimbable(C context, int x, int y, int z) {
        return ClimbableBlocks.isClimbable(state(context, probePos.set(x, y, z)));
    }

    private boolean restsOnAScaffold(C context, int x, int y, int z) {
        return ClimbableBlocks.offersFloor(state(context, probePos.set(x, y - 1, z)));
    }
}
