package io.github.izakyl.folkways.core.build.mixin;

import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FireBlock.class)
public abstract class FireDamageMixin {

    @Inject(method = "tryCatchFire", remap = false, at = @At("HEAD"), require = 1)
    private void folkways$fireDamage(Level level, BlockPos pos, int chance, RandomSource random,
            int age, Direction face, CallbackInfo callback) {
        ChangeCauses.environmental(level, pos);
    }
}
