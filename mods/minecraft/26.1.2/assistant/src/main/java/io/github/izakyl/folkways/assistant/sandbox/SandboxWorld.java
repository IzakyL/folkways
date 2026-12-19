package io.github.izakyl.folkways.assistant.sandbox;

import net.minecraft.server.level.TicketType;

final class SandboxWorld {
    // The sandbox runs a single probe. Its tickets must simulate but never persist.
    static final TicketType TICKET = new TicketType(TicketType.NO_TIMEOUT,
        TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);

    private SandboxWorld() {
    }
}
