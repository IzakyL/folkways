package io.github.izakyl.folkways.talk;

import io.github.izakyl.folkways.core.front.api.read.Residents;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(TalkMod.ID)
public final class TalkMod {

    public static final String ID = "folkways_talk";

    public TalkMod() {
        Residents.listen(TalkNetwork::started);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, TalkConfig.SPEC);
    }
}
