package io.github.izakyl.folkways.vanilla.droppod.liberate.mixin;

import io.github.izakyl.folkways.vanilla.droppod.liberate.LiberatePayload;
import java.util.UUID;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.everla.createliberate.blockentity.StratagemBeaconBlockEntity", remap = false)
abstract class BeaconMixin {
    @Inject(method = "hellpodSpawnPoint", at = @At("HEAD"), cancellable = true)
    private static void release(Level level, Vec3 target, UUID entity, int height, double speed,
                                CallbackInfoReturnable<Vec3> callback) {
        if (LiberatePayload.landing() != null) callback.setReturnValue(LiberatePayload.landing().add(0, 1, 0));
    }
}
