package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.WorkNoise;
import io.github.izakyl.folkways.core.work.api.Worker;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * A berry bush sown from its berries and picked where it stands, as a player picks it: two or three berries off a
 * full bush, which is left with its leaves to bear again. Its thorns keep an aisle beside every row.
 */
public record BerryBush(Block block, Item berry) implements CropBehavior {

    public BerryBush {
        if (!(block instanceof SweetBerryBushBlock)) {
            throw new IllegalArgumentException(block + " is not a berry bush");
        }
    }

    @Override
    public List<Item> seeds() {
        return List.of(berry);
    }

    @Override
    public boolean needsFarmland() {
        return false;
    }

    @Override
    public boolean picksByHand() {
        return true;
    }

    @Override
    public boolean blocksWay() {
        return true;
    }

    // Picked only when full, when a pick gives the most and the bush has done all its growing.
    @Override
    public boolean ripe(LevelReader level, BlockPos base) {
        BlockState state = level.getBlockState(base);
        return state.is(block) && state.getValue(SweetBerryBushBlock.AGE) == SweetBerryBushBlock.MAX_AGE;
    }

    @Override
    public List<Amount> leaves(int roots) {
        return List.of(new Amount(ItemSpec.of(BuiltInRegistries.ITEM.getKey(berry)), 3L * roots));
    }

    // The bush's own pick wants a player, though it only reads the bush and the world's dice: its rules are kept here
    // with the resident as the one picking.
    @Override
    public Optional<Harvest> gather(ServerLevel level, Worker who, List<BlockPos> roots) {
        List<ItemStack> items = new ArrayList<>();
        List<WorkNoise> noises = new ArrayList<>();
        for (BlockPos root : roots) {
            if (!level.isLoaded(root) || !ripe(level, root)) {
                continue;
            }
            BlockState next = level.getBlockState(root).setValue(SweetBerryBushBlock.AGE, 1);
            if (!level.setBlock(root, next, Block.UPDATE_CLIENTS)) {
                continue;
            }
            items.add(new ItemStack(berry, 2 + level.random.nextInt(2)));
            noises.add(WorkNoise.placed(root, next));
            level.playSound(null, root, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F,
                0.8F + level.random.nextFloat() * 0.4F);
            level.gameEvent(GameEvent.BLOCK_CHANGE, root, GameEvent.Context.of(who.body(), next));
        }
        return Optional.of(new Harvest(items, noises, noises.size()));
    }
}
