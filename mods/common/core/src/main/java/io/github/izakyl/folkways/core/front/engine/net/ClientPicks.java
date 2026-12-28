package io.github.izakyl.folkways.core.front.engine.net;

import java.util.function.Consumer;

/** Delivers pick replies to the client listener. */
public final class ClientPicks {
    private static Consumer<PickedPacket> listener = picked -> {};

    private ClientPicks() {
    }

    public static void listen(Consumer<PickedPacket> listener) {
        ClientPicks.listener = listener;
    }

    public static void accept(PickedPacket picked) {
        listener.accept(picked);
    }
}
