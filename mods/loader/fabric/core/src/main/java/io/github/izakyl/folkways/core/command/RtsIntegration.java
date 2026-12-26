package io.github.izakyl.folkways.core.command;

import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.card.net.CardSync;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.command.combat.command.CommandContent;
import io.github.izakyl.folkways.core.command.combat.command.CommandDefenseControl;
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import io.github.izakyl.folkways.core.command.combat.control.SelectionControlContent;
import io.github.izakyl.folkways.core.command.combat.group.GroupContent;
import io.github.izakyl.folkways.core.command.combat.ui.CombatContent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

public final class RtsIntegration {
    private RtsIntegration() {
    }

    public static void install() {
        PlatformModEvent.listen(Declaring.class, CommandContent::declare);
        PlatformModEvent.listen(Declaring.class, GroupContent::declare);
        PlatformModEvent.listen(Declaring.class, SelectionControlContent::declare);
        PlatformModEvent.listen(Declaring.class, CommandDefenseControl::declare);
        PlatformModEvent.listen(RegisteringUi.class, CombatContent::register);
        CardSync.looking(player -> CurrentColony.of(player)
            .flatMap(colony -> colony.service(Commands.SELECTION, CombatSelectionOwnership.class))
            .map(ownership -> ownership.selectedFacilities(player)).orElse(java.util.List.of()));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            CommandContent.left(level, entity);
            SelectionControlContent.left(level, entity);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((connection, server) ->
            SelectionControlContent.loggedOut(connection.player));
    }
}
