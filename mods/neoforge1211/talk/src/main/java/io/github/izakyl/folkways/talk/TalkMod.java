package io.github.izakyl.folkways.talk;

import io.github.izakyl.folkways.core.front.api.read.Residents;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

@Mod(TalkMod.ID)
public final class TalkMod {

    public static final String ID = "folkways_talk";

    public TalkMod(ModContainer container) {
        Residents.listen(TalkNetwork::started);
        container.registerConfig(ModConfig.Type.CLIENT, TalkConfig.SPEC);
    }
}
