package io.github.izakyl.folkways.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.izakyl.folkways.core.combat.api.ColonyDamageEvents;
import io.github.izakyl.folkways.core.world.api.ChangeEvents;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Explosion.class)
abstract class ExplosionDamageMixin {
    @Shadow @Final private Level level;

    @ModifyExpressionValue(method = "explode", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;getEntities("
            + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<Entity> folkways$protectAllies(List<Entity> entities) {
        return ColonyDamageEvents.affected((Explosion) (Object) this, entities);
    }

    @Inject(method = "finalizeExplosion", at = @At("HEAD"))
    private void folkways$damage(boolean particles, CallbackInfo callback) {
        ChangeEvents.explosion(level, ((Explosion) (Object) this).getToBlow());
    }
}
