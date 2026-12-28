package io.github.izakyl.folkways.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.Interests;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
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

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateInterestMixin implements Interests.Cached {

    @Unique private int folkways$generation;
    @Unique private long folkways$bits;
    @Unique private Object folkways$collision;

    @WrapMethod(method = "randomTick")
    private void folkways$growth(ServerLevel level, BlockPos pos, RandomSource random, Operation<Void> original) {
        var block = ((BlockState) (Object) this).getBlock();
        if (block instanceof BonemealableBlock || block instanceof BushBlock || block instanceof LeavesBlock
            || block instanceof FarmBlock || block instanceof GrowingPlantBlock || block instanceof CactusBlock
            || block instanceof SugarCaneBlock) {
            ChangeCauses.growth(() -> original.call(level, pos, random));
        } else {
            original.call(level, pos, random);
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
