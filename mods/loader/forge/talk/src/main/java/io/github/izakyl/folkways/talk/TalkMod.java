package io.github.izakyl.folkways.talk;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(TalkMod.ID)
public final class TalkMod {

    public static final String ID = "folkways_talk";

    public TalkMod(FMLJavaModLoadingContext context) {
        PlayChannel.listen(context.getModEventBus(), () -> TalkNetwork.VERSION, TalkNetwork::register);
        Residents.listen(TalkNetwork::started);
        context.registerConfig(ModConfig.Type.CLIENT, TalkConfig.SPEC);
    }
}
