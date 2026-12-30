package io.github.izakyl.folkways.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.izakyl.folkways.core.combat.api.ColonyDamageEvents;
import io.github.izakyl.folkways.core.world.api.ChangeEvents;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerExplosion.class)
abstract class ExplosionDamageMixin {
    @ModifyExpressionValue(method = "hurtEntities", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;getEntities("
            + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<Entity> folkways$protectAllies(List<Entity> entities) {
        return ColonyDamageEvents.affected((ServerExplosion) (Object) this, entities);
    }

    @Inject(method = "interactWithBlocks", at = @At("HEAD"))
    private void folkways$damage(List<BlockPos> blocks, CallbackInfo callback) {
        ChangeEvents.explosion(((ServerExplosion) (Object) this).level(), blocks);
    }
}
