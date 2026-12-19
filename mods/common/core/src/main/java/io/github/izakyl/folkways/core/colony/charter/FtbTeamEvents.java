package io.github.izakyl.folkways.core.colony.charter;

import java.util.List;
import java.util.function.Consumer;

final class FtbTeamEvents {

    private FtbTeamEvents() {
    }

    static void listen(Runnable settle) throws ReflectiveOperationException {
        Class<?> events = Class.forName("dev.ftb.mods.ftbteams.api.event.TeamEvent");
        Consumer<Object> refresh = event -> settle.run();
        for (String change : List.of("PLAYER_JOINED_PARTY", "PLAYER_LEFT_PARTY", "OWNERSHIP_TRANSFERRED", "DELETED")) {
            var event = events.getField(change);
            event.getType().getMethod("register", Object.class).invoke(event.get(null), refresh);
        }
    }
}
