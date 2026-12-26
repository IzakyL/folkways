package io.github.izakyl.folkways.core.front.client.ponder.mixin;

import net.createmod.catnip.api.config.definition.ConfigValue;
import net.createmod.ponder.impl.client.PonderClientConfig;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ConfigValue.class, remap = false)
abstract class PonderConfigMixin<T> {
    @Shadow private T value;
    @Shadow @Final public T defaultValue;

    // Ponder 1.0.52 registers its client config after NeoForge 26.1.2 loads client files.
    // Use Ponder's own defaults for the two playback options until Catnip supplies a value.
    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void folkways$playbackDefault(CallbackInfoReturnable<T> callback) {
        if (value != null) return;
        PonderClientConfig config = PonderClientConfig.INSTANCE;
        Object option = this;
        if (config != null && (option == config.editingMode || option == config.comfyReading)) {
            callback.setReturnValue(defaultValue);
        }
    }
}
