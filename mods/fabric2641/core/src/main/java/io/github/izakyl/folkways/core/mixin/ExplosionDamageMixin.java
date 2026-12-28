package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.world.api.ChangeEvents;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerExplosion.class)
abstract class ExplosionDamageMixin {
    @Inject(method = "interactWithBlocks", at = @At("HEAD"))
    private void folkways$damage(List<BlockPos> blocks, CallbackInfo callback) {
        ChangeEvents.explosion(((ServerExplosion) (Object) this).level(), blocks);
    }
}
