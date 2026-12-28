package io.github.izakyl.folkways.core.shell.create.rail.domain.mixin;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import io.github.izakyl.folkways.core.shell.create.rail.passage.Ridership;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Forge 47 only fires living entity ticks. Passengers still need recovery while their AI is idle.
@Mixin(value = CarriageContraptionEntity.class, remap = false)
public abstract class CarriageTickMixin {
    @Inject(method = {"tick", "m_8119_"}, at = @At("RETURN"), require = 1)
    private void folkways$recoverPassengers(CallbackInfo info) {
        Ridership.recoverPassengers((CarriageContraptionEntity) (Object) this);
    }
}
