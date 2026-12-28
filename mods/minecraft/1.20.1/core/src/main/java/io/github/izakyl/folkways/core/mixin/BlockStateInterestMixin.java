package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.Interests;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateInterestMixin implements Interests.Cached {

    @Unique private int folkways$generation;
    @Unique private long folkways$bits;
    @Unique private Object folkways$collision;

    @Redirect(method = "randomTick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/Block;randomTick("
            + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void folkways$growth(Block block, BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (block instanceof BonemealableBlock || block instanceof BushBlock || block instanceof LeavesBlock
            || block instanceof FarmBlock || block instanceof GrowingPlantBlock || block instanceof CactusBlock
            || block instanceof SugarCaneBlock) {
            ChangeCauses.growth(() -> block.randomTick(state, level, pos, random));
        } else {
            block.randomTick(state, level, pos, random);
        }
    }

    @Override
    public Object folkways$collision() {
        if (folkways$collision == null) {
            folkways$collision = Interests.collision((BlockState) (Object) this);
        }
        return folkways$collision;
    }

    @Override
    public long folkways$interest(int generation) {
        if (folkways$generation != generation) {
            folkways$collision = null;
            folkways$bits = Interests.compute((BlockState) (Object) this);
            folkways$generation = generation;
        }
        return folkways$bits;
    }
}
