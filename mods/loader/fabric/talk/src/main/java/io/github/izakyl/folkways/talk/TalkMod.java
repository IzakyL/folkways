package io.github.izakyl.folkways.talk;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import net.fabricmc.api.ModInitializer;

public final class TalkMod implements ModInitializer {
    public static final String ID = "folkways_talk";

    @Override
    public void onInitialize() {
        PlayChannel.listen(() -> TalkNetwork.VERSION, TalkNetwork::register);
        Residents.listen(TalkNetwork::started);
    }
}
