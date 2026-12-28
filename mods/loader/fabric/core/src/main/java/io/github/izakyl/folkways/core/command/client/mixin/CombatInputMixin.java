package io.github.izakyl.folkways.core.command.client.mixin;

import io.github.izakyl.folkways.core.command.client.RtsClient;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class CombatInputMixin {
    @Inject(method = "tick", at = @At("RETURN"))
    private void folkways$movePlayer(CallbackInfo callback) {
        RtsClient.movePlayer((KeyboardInput) (Object) this);
    }
}
