package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.work.api.ToolNeed;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

public final class FarmPlatform {
    public static final ToolNeed AXE = new ToolNeed.Tagged(ItemTags.AXES);
    public static final ToolNeed HOE = new ToolNeed.Tagged(ItemTags.HOES);
    public static final ToolNeed SHEARS = new ToolNeed.Ability(stack -> stack.is(Items.SHEARS));

    private FarmPlatform() {
    }

    public static void install() {
        ServerWorldEvents.LOAD.register((server, level) -> CropCare.refresh(level));
        ServerChunkEvents.CHUNK_LOAD.register(FarmPlatform::loaded);
        ServerWorldEvents.UNLOAD.register((server, level) -> CropCare.unloaded(level));
    }

    private static void loaded(ServerLevel level, LevelChunk chunk) {
        CropCare.refresh(level).validate(chunk);
    }

    // Fabric 26.4 also reports whether the chunk was generated. Both paths need validation.
    private static void loaded(ServerLevel level, LevelChunk chunk, boolean generated) {
        loaded(level, chunk);
    }

    public static void grown(ServerLevel level, BlockPos pos) {
        CropCare.grown(level, pos);
    }

    static boolean canGrow(BonemealableBlock plant, LevelReader level, BlockPos at, BlockState state) {
        return CropRules.canGrow(plant, level, at, state);
    }

    static boolean edible(ItemStack stack) {
        return CropRules.edible(stack);
    }

    public static float compostChance(ItemStack stack) {
        return CropRules.compostChance(stack);
    }

    public static boolean canTill(ItemStack hoe) {
        return hoe.is(ItemTags.HOES);
    }

    // A planning query must not execute the hoe's world-changing use action.
    // Tillage supplies an upward hit with free space above and follows intermediate dirt states.
    static BlockState tilled(BlockState state, UseOnContext context) {
        if (state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ROOTED_DIRT)) {
            return Blocks.DIRT.defaultBlockState();
        }
        if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.DIRT)) {
            return Blocks.FARMLAND.defaultBlockState();
        }
        return null;
    }

    static boolean fertilize(ItemStack meal, ServerLevel level, BlockPos at) {
        return BoneMealItem.growCrop(meal, level, at);
    }
}
