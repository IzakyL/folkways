package io.github.izakyl.folkways.vanilla.mixin;

import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class NightSkipMixin {
    @Unique
    private long folkways$dayTime;

    @Inject(method = "tick", at = @At("HEAD"))
    private void folkways$beforeSkip(BooleanSupplier hasTime, CallbackInfo callback) {
        ServerLevel level = (ServerLevel) (Object) this;
        folkways$dayTime = level.getDayTime();
    }

    // Fabric has no event for this. The clock has just been moved on and nothing else moved it in this tick.
    @Inject(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;wakeUpAllPlayers()V"))
    private void folkways$skipped(BooleanSupplier hasTime, CallbackInfo callback) {
        ServerLevel level = (ServerLevel) (Object) this;
        LivingContent.sleepFinished(level, level.getDayTime() - folkways$dayTime);
    }
}
