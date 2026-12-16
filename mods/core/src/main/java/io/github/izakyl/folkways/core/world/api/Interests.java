package io.github.izakyl.folkways.core.world.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class Interests {

    public static final long STATE_ONLY = Long.MIN_VALUE;
    private static final Map<String, Long> NAMES = new LinkedHashMap<>();
    private static final List<Predicate<BlockState>> TESTS = new ArrayList<>();
    private static int generation = 1;

    public static final long ANY = register("any", state -> true);
    public static final long BLOCK_TYPE = register("block_type", state -> true);
    public static final long SOLID = register("solid", BlockState::blocksMotion);
    public static final long PASSABLE = register("passable", state -> !state.blocksMotion());
    public static final long LIGHT_EMITTING = register("light_emitting", state -> state.getLightEmission() > 0);
    public static final long CROP = register("crop", state -> state.getBlock() instanceof CropBlock);
    public static final long FARMLAND = register("farmland", state -> state.getBlock() instanceof FarmBlock);
    public static final long BED = register("bed", state -> state.getBlock() instanceof BedBlock);
    public static final long CONTAINER = register("container", BlockState::hasBlockEntity);
    public static final long DOOR = register("door", state -> state.getBlock() instanceof DoorBlock);

    public static final long NON_AIR = register("non_air", state -> !state.isAir());
    public static final long SCAFFOLDING = register("scaffolding",
        state -> state.is(net.minecraft.world.level.block.Blocks.SCAFFOLDING));

    public static final long FLUID = register("fluid", state -> !state.getFluidState().isEmpty());
    public static final long FENCE_GATE = register("fence_gate", state -> state.getBlock() instanceof FenceGateBlock);
    public static final long DYNAMIC_SHAPE = register("dynamic_shape", state -> state.getBlock().hasDynamicShape());
    public static final long FOOTING = register("footing",
        state -> ClimbableBlocks.isClimbable(state) || ClimbableBlocks.offersFloor(state)
            || Footing.forbidsStandingAbove(state));

    private Interests() {
    }

    public static synchronized long register(String name, Predicate<BlockState> predicate) {
        if (NAMES.containsKey(name)) {
            throw new IllegalArgumentException("Duplicate block interest: " + name);
        }
        if (TESTS.size() == 63) {
            throw new IllegalStateException("Too many block interests");
        }
        long bit = 1L << TESTS.size();
        NAMES.put(name, bit);
        TESTS.add(predicate);
        invalidate();
        return bit;
    }

    public static void invalidate() {
        generation++;
    }

    public interface Cached {
        long folkways$interest(int generation);

        Object folkways$collision();
    }

    public static long of(BlockState state) {
        return ((Cached) state).folkways$interest(generation);
    }

    public static long compute(BlockState state) {
        long bits = 0;
        for (int i = 0; i < TESTS.size(); i++) {
            if (TESTS.get(i).test(state)) {
                bits |= 1L << i;
            }
        }
        return bits;
    }

    public static Object collision(BlockState state) {
        // Vanilla's non-dynamic shape cache is static, except for fluid collision with an entity context.
        // Do not assume the same contract is sufficient for arbitrary modded collision implementations.
        if (state.getBlock().hasDynamicShape() || state.getBlock() instanceof LiquidBlock
                || !BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft")) {
            return state;
        }
        try {
            return state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
        } catch (RuntimeException dynamicShape) {
            // A block whose shape requires a live world cannot be compared statically.
            return state;
        }
    }

    private static boolean sameSupport(BlockState before, BlockState after) {
        try {
            return before.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.UP)
                    == after.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.UP)
                && before.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.DOWN)
                    == after.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.DOWN);
        } catch (RuntimeException dynamicShape) {
            return false;
        }
    }

    public static long change(BlockState before, BlockState after) {
        long bits = of(before) | of(after);
        if (before.getBlock() == after.getBlock()) {
            bits |= STATE_ONLY;
            bits &= ~BLOCK_TYPE;
            if (before.blocksMotion() == after.blocksMotion()
                    && java.util.Objects.equals(((Cached) before).folkways$collision(), ((Cached) after).folkways$collision())
                    && sameSupport(before, after)) {
                bits &= ~(SOLID | PASSABLE);
            }
        }
        return bits;
    }
}
