package io.github.izakyl.folkways.core.command.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyMapping.class)
abstract class CombatKeyMixin {
    @Shadow @Final private static Map<String, KeyMapping> ALL;
    @Shadow @Final private static Map<InputConstants.Key, KeyMapping> MAP;

    // Vanilla dispatches each key to only one binding. The RTS screen reads its
    // shortcuts directly, so they must never displace movement or inventory keys.
    @Inject(method = "resetMapping", at = @At("RETURN"))
    private static void folkways$keepGameplayKeys(CallbackInfo callback) {
        if (MAP.values().removeIf(mapping -> mapping.getName().startsWith("key.folkways.rts."))) {
            for (KeyMapping mapping : ALL.values()) {
                if (!mapping.getName().startsWith("key.folkways.rts.")) {
                    MAP.putIfAbsent(InputConstants.getKey(mapping.saveString()), mapping);
                }
            }
        }
    }
}
