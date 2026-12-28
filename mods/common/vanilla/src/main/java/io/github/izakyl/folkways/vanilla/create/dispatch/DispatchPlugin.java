package io.github.izakyl.folkways.vanilla.create.dispatch;

import io.github.izakyl.folkways.core.shell.create.dispatch.MailGate;

public final class DispatchPlugin {

    private DispatchPlugin() {
    }

    public static void install() {
        MailGate.install((colony, order, train, station) -> colony
            .service(DispatchContent.ID, DispatchPresence.class)
            .flatMap(presence -> presence.boards(order, train, station)));
    }

    public static void stopped() {
        DispatchRoutes.forgetServer();
    }
}
