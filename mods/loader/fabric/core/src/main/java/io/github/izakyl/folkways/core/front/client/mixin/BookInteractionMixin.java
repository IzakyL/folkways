package io.github.izakyl.folkways.core.front.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.izakyl.folkways.core.front.client.ClientEvents;
import io.github.izakyl.folkways.core.front.client.FolkwaysClientGameEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class BookInteractionMixin {
    // Check the hand vanilla is about to use. A main-hand action still has priority over an off-hand book.
    @Inject(method = "startUseItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/player/LocalPlayer;getItemInHand(Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/item/ItemStack;"),
        cancellable = true)
    private void folkways$useBook(CallbackInfo callback, @Local InteractionHand hand) {
        if (ClientEvents.useBook(hand)) {
            callback.cancel();
        }
    }

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void folkways$leaveDraft(Screen screen, CallbackInfo callback) {
        if (FolkwaysClientGameEvents.dropBeforePause(screen)) {
            callback.cancel();
        }
    }
}
