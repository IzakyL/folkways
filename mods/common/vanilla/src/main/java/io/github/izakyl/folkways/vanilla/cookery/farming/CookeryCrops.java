package io.github.izakyl.folkways.vanilla.cookery.farming;

import static io.github.izakyl.folkways.vanilla.cookery.CookeryRecipes.value;

import com.github.ysbbbbbb.kaleidoscopecookery.block.crop.RiceCropBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.work.api.WorkNoise;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.vanilla.farming.CropBehavior;
import io.github.izakyl.folkways.vanilla.farming.CropBehaviors;
import io.github.izakyl.folkways.vanilla.farming.FarmPlatform;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;

public final class CookeryCrops {
    private static boolean registered;

    private CookeryCrops() {
    }

    public static synchronized void register() {
        if (registered) return;
        CropBehaviors.register(new Rice());
        // Older Cookery releases have rice and vegetables but no tea registration.
        BuiltInRegistries.BLOCK.getOptional(PlatformIds.of("kaleidoscope_cookery", "tea_tree")).ifPresent(tea -> {
            var seed = BuiltInRegistries.ITEM.getOptional(PlatformIds.of("kaleidoscope_cookery", "tea_seed"));
            var leaves = BuiltInRegistries.ITEM.getOptional(PlatformIds.of("kaleidoscope_cookery", "fresh_tea_leaves"));
            if (tea.getStateDefinition().getProperty("age") instanceof IntegerProperty age
                    && seed.isPresent() && leaves.isPresent()) {
                int ripe = java.util.Collections.max(age.getPossibleValues());
                CropBehaviors.register(new Picking(tea, seed.get(), false, 3, age,
                    state -> state.getValue(age) == ripe, level -> leaves.get()));
            }
        });
        CropBehaviors.register(new Picking(value(ModBlocks.TOMATO_CROP), value(ModItems.TOMATO_SEED),
            true, 5, CropBlock.AGE, CookeryCrops::ripeCrop, level -> value(ModItems.TOMATO)));
        CropBehaviors.register(new Picking(value(ModBlocks.CHILI_CROP), value(ModItems.CHILI_SEED),
            true, 5, CropBlock.AGE, CookeryCrops::ripeCrop, level -> level.getRandom().nextInt(5) == 0
                ? value(ModItems.GREEN_CHILI) : value(ModItems.RED_CHILI)));
        CropBehaviors.register(new Lettuce());
        registered = true;
    }

    private record Rice() implements CropBehavior {
        public boolean blockSurvey() { return true; }
        public Block block() { return value(ModBlocks.RICE_CROP); }
        public List<Item> seeds() { return List.of(value(ModItems.WILD_RICE_SEED), value(ModItems.RICE_SEED)); }
        public boolean needsFarmland() { return false; }
        public BlockState planted() { return block().defaultBlockState().setValue(RiceCropBlock.WATERLOGGED, true); }
        public int reach() { return 2; }
        public List<BlockPos> placementCells(BlockPos base) { return List.of(base, base.above(), base.above(2)); }

        public Optional<BlockState> tilled(Level level, BlockPos ground, ItemStack hoe) {
            // Cookery's HoeUseEvent handles this in a Player event, outside getToolModifiedState.
            // Keep its three native soils and real hoe requirement, without impersonating a player.
            BlockState soil = level.getBlockState(ground);
            return hoe.getItem() instanceof HoeItem && FarmPlatform.canTill(hoe)
                && (soil.is(Blocks.DIRT) || soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.DIRT_PATH))
                && level.getBlockState(ground.above()).is(Blocks.WATER)
                ? Optional.of(Blocks.FARMLAND.defaultBlockState()) : Optional.empty();
        }

        public boolean canPlant(LevelReader level, BlockPos base) {
            return base.getY() < level.getMaxBuildHeight() - 2 && level.getFluidState(base).is(FluidTags.WATER)
                && level.getBlockState(base.above()).isAir() && level.getBlockState(base.above(2)).isAir()
                && planted().canSurvive(level, base);
        }

        public boolean ripe(LevelReader level, BlockPos base) {
            BlockState state = level.getBlockState(base);
            return state.is(block()) && state.getValue(RiceCropBlock.LOCATION) == RiceCropBlock.DOWN
                && ((CropBlock) block()).isMaxAge(state);
        }

        public List<BlockPos> attached(LevelReader level, List<BlockPos> roots) {
            List<BlockPos> parts = new ArrayList<>();
            for (BlockPos root : roots) {
                for (int up = 1; up <= 2; up++) {
                    if (level.getBlockState(root.above(up)).is(block())) parts.add(root.above(up));
                }
            }
            return List.copyOf(parts);
        }
    }

    private record Lettuce() implements CropBehavior {
        public boolean blockSurvey() { return true; }
        public Block block() { return value(ModBlocks.LETTUCE_CROP); }
        public List<Item> seeds() { return List.of(value(ModItems.LETTUCE_SEED)); }
        public boolean needsFarmland() { return true; }
        public boolean ripe(LevelReader level, BlockPos base) {
            BlockState state = level.getBlockState(base);
            return state.is(block()) && ((CropBlock) block()).isMaxAge(state);
        }
    }

    private static boolean ripeCrop(BlockState state) {
        return ((CropBlock) state.getBlock()).isMaxAge(state);
    }

    // These native crop interactions require a Player despite only reading the crop, RNG and world. Keep their
    // exact harvest/reset rules here with the real resident as actor, rather than impersonating a player.
    private record Picking(Block block, Item seed, boolean needsFarmland, int afterAge,
                           IntegerProperty age, Predicate<BlockState> mature, Function<ServerLevel, Item> pick)
            implements CropBehavior {
        public boolean blockSurvey() { return true; }
        public List<Item> seeds() { return List.of(seed); }
        public boolean ripe(LevelReader level, BlockPos base) {
            BlockState state = level.getBlockState(base);
            return state.is(block) && mature.test(state);
        }

        public Optional<Harvest> gather(ServerLevel level, Worker who, List<BlockPos> roots) {
            List<ItemStack> items = new ArrayList<>();
            List<WorkNoise> noises = new ArrayList<>();
            for (BlockPos root : roots) {
                if (!level.isLoaded(root) || !ripe(level, root)) continue;
                Item result = pick.apply(level);
                BlockState next = block.defaultBlockState().setValue(age, afterAge);
                if (!level.setBlock(root, next, Block.UPDATE_CLIENTS)) continue;
                items.add(new ItemStack(result));
                noises.add(WorkNoise.placed(root, next));
                try {
                    level.playSound(null, root, SoundEvents.CROP_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
                    level.gameEvent(GameEvent.BLOCK_CHANGE, root, GameEvent.Context.of(who.body(), next));
                } catch (RuntimeException | LinkageError broken) {
                    // The crop already regrew: settle its fruit rather than losing it or rolling the harvest again.
                    org.slf4j.LoggerFactory.getLogger("folkways-cookery").warn("crop {} changed before notification failed", root, broken);
                }
            }
            return Optional.of(new Harvest(items, noises, noises.size()));
        }
    }
}
