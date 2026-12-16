package io.github.izakyl.folkways.vanilla.cookery.orchard;

import com.crazydatavolt.kaleidoscopeorchard.block.FruitTreeRootBlock;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.vanilla.farming.CropBehavior;
import io.github.izakyl.folkways.vanilla.farming.HarvestMethod;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;

/**
 * An Orchard fruit tree. Every kind is planted from the one fruit-tree sapling; an orange, kiwi or lemon tree is the
 * sapling grafted with its fruit, as a player grafts it, so the fruit goes into the ground with it.
 *
 * <p>The tree feeds through the root it grows from, which drinks the soil round it and leaves coarse dirt. Coarse dirt
 * beside a root is hoed loose again, so the tree goes on bearing.
 */
record FruitTree(Block block, Item sapling, Optional<Item> graft, FruitPicking pick) implements CropBehavior {

    @Override
    public List<Item> seeds() {
        return List.of(sapling);
    }

    @Override
    public boolean needsFarmland() {
        return false;
    }

    @Override
    public boolean tree() {
        return true;
    }

    @Override
    public Optional<HarvestMethod> picking() {
        return Optional.of(pick);
    }

    @Override
    public List<Need> plantingMaterials(int plants) {
        return graft.map(fruit -> List.of(new Need(ItemSpec.of(BuiltInRegistries.ITEM.getKey(fruit)), plants)))
            .orElseGet(List::of);
    }

    @Override
    public boolean plant(ServerLevel level, Worker who, BlockPos base, ItemStack seed, List<ItemStack> supplied) {
        if (seed.isEmpty() || !seed.is(sapling) || !canPlant(level, base)) return false;
        ItemStack fruit = graft.flatMap(item -> supplied.stream().filter(stack -> !stack.isEmpty() && stack.is(item))
            .findFirst()).orElse(ItemStack.EMPTY);
        if (graft.isPresent() && fruit.isEmpty()) return false;
        if (!level.setBlock(base, planted(), Block.UPDATE_ALL)) return false;
        seed.shrink(1);
        fruit.shrink(1);
        return true;
    }

    @Override
    public boolean plant(ServerLevel level, Worker who, BlockPos base, ItemStack seed) {
        return plant(level, who, base, seed, List.of());
    }

    // A tree is felled or picked as trees are, never cut as a herb.
    @Override
    public boolean ripe(LevelReader level, BlockPos base) {
        return false;
    }

    // The root drinks from the three by three round it and the layer below: ground level with a root, or one under it.
    @Override
    public Optional<BlockState> tilled(Level level, BlockPos ground, ItemStack hoe) {
        if (!level.getBlockState(ground).is(Blocks.COARSE_DIRT) || !hoe.canPerformAction(ItemAbilities.HOE_TILL)) {
            return Optional.empty();
        }
        BlockState above = level.getBlockState(ground.above());
        if (!above.isAir() && !above.canBeReplaced()) {
            return Optional.empty();
        }
        for (BlockPos near : BlockPos.betweenClosed(ground.offset(-1, 0, -1), ground.offset(1, 1, 1))) {
            if (level.getBlockState(near).getBlock() instanceof FruitTreeRootBlock) {
                return Optional.of(Blocks.DIRT.defaultBlockState());
            }
        }
        return Optional.empty();
    }
}
