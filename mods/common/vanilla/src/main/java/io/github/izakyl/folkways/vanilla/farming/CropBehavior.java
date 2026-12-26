package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.WorkNoise;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.support.Leaves;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** A crop's placement and harvest rules, registered by the plugin that knows its native lifecycle. */
public interface CropBehavior {
    Block block();

    // Preferred sowing goods first. Different items can plant the same crop without being interchangeable food.
    List<Item> seeds();

    boolean needsFarmland();

    // A sapling planted the plugin's way still grows into a tree: it is staked, felled and picked like any other,
    // and the behavior only says how it goes into the ground and how the ground round it is kept.
    default boolean tree() {
        return false;
    }

    // How to pick what a tree bears and leave the tree standing. A tree that has one is offered twice, to fell and to
    // pick.
    default Optional<HarvestMethod> picking() {
        return Optional.empty();
    }

    // A plant nobody walks through though nothing stops them, such as a thorny bush, keeps aisles as a stalk does.
    // Whether the crop is picked off its stand by hand, as berries are off a bush, rather than cut.
    default boolean picksByHand() {
        return false;
    }

    default boolean blocksWay() {
        return false;
    }

    default List<io.github.izakyl.folkways.core.work.api.Need> plantingMaterials(int plants) {
        return List.of();
    }

    default boolean sowsAt(BlockPos ground, int minX, int minZ, java.util.Set<BlockPos> plot) {
        return true;
    }

    // A stalk in the way keeps the field's aisles bare, unless the crop's own sowsAt already spaces it.
    default boolean aisles() {
        return true;
    }

    // What the plot is framed with before it is sown, such as a pergola's posts and roof. The frame goes up a cell
    // at a time, each cell its own piece of work done from where a body can reach it.
    default Optional<io.github.izakyl.folkways.core.item.api.ItemSpec> frame() {
        return Optional.empty();
    }

    // The frame cells that can be laid now, each against what already stands. The plot is its ground cells.
    default List<BlockPos> frameCells(LevelReader level, java.util.Set<BlockPos> plot) {
        return List.of();
    }

    // Lays one frame cell from the supplied frame goods, using up exactly what it lays.
    default boolean lay(ServerLevel level, Worker who, BlockPos at, List<ItemStack> supplied) {
        return false;
    }

    default boolean plant(ServerLevel level, Worker who, BlockPos base, ItemStack seed, List<ItemStack> supplied) {
        return plant(level, who, base, seed);
    }

    // Native preparation that does not go through a hoe's usual tool action, such as a flooded rice paddy.
    // Planning and work ask the same question without changing the soil or the block above it.
    default Optional<BlockState> tilled(Level level, BlockPos ground, ItemStack hoe) {
        return Optional.empty();
    }

    default BlockState planted() {
        return block().defaultBlockState();
    }

    default boolean canPlant(LevelReader level, BlockPos base) {
        BlockState existing = level.getBlockState(base);
        return (existing.isAir() || existing.canBeReplaced()) && planted().canSurvive(level, base);
    }

    default List<BlockPos> placementCells(BlockPos base) {
        return List.of(base);
    }

    default boolean plant(ServerLevel level, Worker who, BlockPos base, ItemStack seed) {
        if (!(seed.getItem() instanceof BlockItem item) || !canPlant(level, base)) {
            return false;
        }
        List<BlockPos> cells = placementCells(base);
        if (cells.stream().anyMatch(cell -> !level.isLoaded(cell))) return false;
        List<BlockState> beforeStates = cells.stream().map(level::getBlockState).toList();
        BlockPlaceContext context = new BlockPlaceContext(new UseOnContext(level, null, InteractionHand.MAIN_HAND,
            seed, new BlockHitResult(Vec3.atCenterOf(base.below()), Direction.UP, base.below(), false)) { });
        int before = seed.getCount();
        try {
            if (item.place(context).consumesAction() && seed.getCount() == before - 1
                    && level.getBlockState(base).is(block())) return true;
        } catch (RuntimeException | LinkageError broken) {
            restore(level, cells, beforeStates);
            seed.setCount(before);
            throw broken;
        }
        restore(level, cells, beforeStates);
        seed.setCount(before);
        return false;
    }

    private static void restore(ServerLevel level, List<BlockPos> cells, List<BlockState> states) {
        // Restore the whole original structure before notifying neighbors; a half-restored rice column collapses.
        for (int index = cells.size() - 1; index >= 0; index--) {
            level.setBlock(cells.get(index), states.get(index), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        for (int index = 0; index < cells.size(); index++) {
            level.updateNeighborsAt(cells.get(index), states.get(index).getBlock());
        }
    }

    boolean ripe(LevelReader level, BlockPos base);

    default List<BlockPos> harvest(LevelReader level, BlockPos base) {
        return ripe(level, base) ? List.of(base) : List.of();
    }

    // Other cells claimed by that root, even when only the root has drops.
    default List<BlockPos> attached(LevelReader level, List<BlockPos> roots) {
        return List.of();
    }

    // Opt in only when harvest/attached/frame queries read block states within reach() of the marked ground
    // or crop base. Unknown integrations keep their surveys periodic (they may consult entities, light or time).
    default boolean blockSurvey() {
        return false;
    }

    default int frameReach() {
        return reach();
    }

    default int reach() {
        return 1;
    }

    default List<Amount> leaves(int roots) {
        return Leaves.room(roots * 3);
    }

    default Optional<Harvest> gather(ServerLevel level, Worker who, List<BlockPos> roots) {
        return Optional.empty();
    }

    record Harvest(List<ItemStack> items, List<WorkNoise> noises, int worked) {
        public Harvest {
            items = items.stream().map(ItemStack::copy).toList();
            noises = List.copyOf(noises);
        }
    }
}
