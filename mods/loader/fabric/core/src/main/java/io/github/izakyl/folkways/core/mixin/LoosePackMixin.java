package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.library.LooseFolder;
import java.util.function.Consumer;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.ServerPacksSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BuiltInPackSource.class)
abstract class LoosePackMixin {
    // Both integrated and dedicated servers discover built-in packs here. Skip client asset discovery.
    @Inject(method = "loadPacks", at = @At("RETURN"))
    private void folkways$library(Consumer<Pack> packs, CallbackInfo callback) {
        if ((Object) this instanceof ServerPacksSource) {
            LooseFolder.collect(packs);
        }
    }
}
