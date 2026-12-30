package io.github.izakyl.folkways.vanilla.cookery.orchard;

import com.crazydatavolt.kaleidoscopeorchard.block.FruitLeavesBlock;
import com.crazydatavolt.kaleidoscopeorchard.block.FruitSaplingBlock;
import com.crazydatavolt.kaleidoscopeorchard.block.FruitTreeLeavesBlock;
import com.crazydatavolt.kaleidoscopeorchard.block.FruitTreeLogBlock;
import com.crazydatavolt.kaleidoscopeorchard.block.FruitTreeRootBlock;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.ToolUse;
import io.github.izakyl.folkways.core.work.api.WorkNoise;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Xp;
import io.github.izakyl.folkways.core.work.support.Leaves;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import io.github.izakyl.folkways.vanilla.farming.Felling;
import io.github.izakyl.folkways.vanilla.farming.HarvestMethod;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Picks the ripe fruit off an Orchard tree and leaves the tree standing, as a player picks it by hand: the fruit
 * leaves go back to bud, and a well-fed root gives more fruit a pick.
 */
final class FruitPicking implements HarvestMethod {

    // The leaves' own search for the root that feeds them.
    private static final int ROOT_RANGE = 20;
    private static final int ROOT_CELLS = 100;
    private static final int MAX_CANOPY_CELLS = 512;
    private static final int RICH = 6;
    private static final int RIPE = 7;

    private final Map<Block, Item> fruits;

    FruitPicking(Map<Block, Item> fruits) {
        this.fruits = Map.copyOf(fruits);
    }

    @Override
    public boolean supports(Block crop) {
        return crop instanceof FruitSaplingBlock;
    }

    @Override
    public boolean leavesStanding() {
        return true;
    }

    @Override
    public List<ToolUse> tools() {
        return List.of();
    }

    // One kind of fruit, at most a handful a leaf.
    @Override
    public List<Amount> leaves(int roots) {
        return Leaves.room(1 + roots * 6 / 64);
    }

    // The ripe fruit of the tree whose trunk rises from its root on this base: every leaf the trunk holds up, through
    // no more leaves than the leaf itself keeps to a log.
    @Override
    public List<BlockPos> ripe(LevelReader level, BlockPos base) {
        if (!(level.getBlockState(base).getBlock() instanceof FruitTreeLogBlock)
                || !(level.getBlockState(base.below()).getBlock() instanceof FruitTreeRootBlock)) {
            return List.of();
        }
        List<BlockPos> logs = Felling.tree(level, base);
        Set<BlockPos> seen = new HashSet<>(logs);
        List<BlockPos> ripe = new ArrayList<>();
        List<BlockPos> ring = logs;
        int canopy = 0;
        for (int step = 1; step < LeavesBlock.DECAY_DISTANCE && !ring.isEmpty(); step++) {
            List<BlockPos> next = new ArrayList<>();
            for (BlockPos cell : ring) {
                for (Direction side : Direction.values()) {
                    BlockPos leaf = cell.relative(side);
                    if (!seen.add(leaf) || !level.hasChunkAt(leaf)) continue;
                    BlockState state = level.getBlockState(leaf);
                    if (!(state.getBlock() instanceof FruitTreeLeavesBlock) || state.getValue(LeavesBlock.PERSISTENT)
                            || step > state.getValue(LeavesBlock.DISTANCE)) {
                        continue;
                    }
                    if (++canopy > MAX_CANOPY_CELLS) return List.copyOf(ripe);
                    next.add(leaf);
                    if (ripe(state)) ripe.add(leaf);
                }
            }
            ring = next;
        }
        return List.copyOf(ripe);
    }

    @Override
    public Outcome harvest(ServerLevel level, Worker who, Block crop, List<BlockPos> roots) {
        List<ItemStack> made = new ArrayList<>();
        List<WorkNoise> heard = new ArrayList<>();
        for (BlockPos leaf : roots) {
            if (!level.isLoaded(leaf)) continue;
            BlockState state = level.getBlockState(leaf);
            Item fruit = fruits.get(state.getBlock());
            if (fruit == null || !ripe(state)) continue;
            int bonus = Math.max(nutrition(level, leaf) - RICH, 0);
            BlockState next = state.setValue(FruitLeavesBlock.AGE, 0);
            if (!level.setBlock(leaf, next, Block.UPDATE_ALL)) continue;
            made.add(new ItemStack(fruit, level.random.nextIntBetweenInclusive(1, 2 + bonus)));
            heard.add(WorkNoise.placed(leaf, next));
            level.playSound(null, leaf, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F,
                0.8F + level.random.nextFloat() * 0.4F);
        }
        if (heard.isEmpty()) return Outcome.done();
        return new Outcome.Done(heard, made, Optional.of(new Xp(FarmingContent.trade(), heard.size())));
    }

    private static boolean ripe(BlockState state) {
        return state.getBlock() instanceof FruitLeavesBlock
            && state.getValue(FruitLeavesBlock.AGE) == RIPE;
    }

    // How well the root under the leaf's tree is fed, found the way the leaf itself looks for it.
    private static int nutrition(LevelReader level, BlockPos leaf) {
        Set<BlockPos> visited = new LinkedHashSet<>();
        Deque<BlockPos> stack = new ArrayDeque<>();
        stack.push(leaf);
        visited.add(leaf);
        while (!stack.isEmpty() && visited.size() <= ROOT_CELLS) {
            BlockPos current = stack.pop();
            if (!level.hasChunkAt(current)) return 0;
            if (level.getBlockState(current).getBlock() instanceof FruitTreeLogBlock) {
                if (!level.hasChunkAt(current.below())) return 0;
                BlockState below = level.getBlockState(current.below());
                if (below.getBlock() instanceof FruitTreeRootBlock) return below.getValue(FruitTreeRootBlock.NUTRITION);
            }
            if (Math.max(Math.abs(current.getX() - leaf.getX()), Math.max(Math.abs(current.getY() - leaf.getY()),
                    Math.abs(current.getZ() - leaf.getZ()))) >= ROOT_RANGE) {
                continue;
            }
            for (Direction side : new Direction[] {Direction.UP, Direction.EAST, Direction.WEST, Direction.SOUTH,
                    Direction.NORTH, Direction.DOWN}) {
                BlockPos near = current.relative(side);
                if (!level.hasChunkAt(near)) return 0;
                Block block = level.getBlockState(near).getBlock();
                if ((block instanceof FruitTreeLeavesBlock || block instanceof FruitTreeLogBlock) && visited.add(near)) {
                    stack.push(near);
                }
            }
        }
        return 0;
    }
}
