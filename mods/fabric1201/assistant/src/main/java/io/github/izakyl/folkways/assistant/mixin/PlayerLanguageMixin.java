package io.github.izakyl.folkways.assistant.mixin;

import io.github.izakyl.folkways.assistant.PlayerLanguage;
import net.minecraft.network.protocol.game.ServerboundClientInformationPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// In 1.20.1 vanilla discards the language. Keep it on the connection across player respawns.
@Mixin(ServerGamePacketListenerImpl.class)
abstract class PlayerLanguageMixin implements PlayerLanguage {
    @Unique private String folkways$language = "en_us";

    @Inject(method = "handleClientInformation", at = @At("RETURN"))
    private void folkways$updateLanguage(ServerboundClientInformationPacket packet, CallbackInfo callback) {
        folkways$language = packet.language();
    }

    @Override
    public String folkways$language() {
        return folkways$language;
    }
}
