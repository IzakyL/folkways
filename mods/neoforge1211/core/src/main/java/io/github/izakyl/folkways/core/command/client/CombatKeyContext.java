package io.github.izakyl.folkways.core.command.client;

import io.github.izakyl.folkways.core.command.combat.ui.CombatContent;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.client.Overhead;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;

/** Facility keys conflict with command keys and other slots in the same camera mode. */
enum CombatKeyContext implements IKeyConflictContext {
    COMMAND, WASD, GRID;

    @Override
    public boolean isActive() {
        return Overhead.activeScreen()
            && OverheadTools.selected().filter(tool -> tool.id().equals(CombatContent.ID)).isPresent()
            && (this == COMMAND || Overhead.edgeScroll() == (this == GRID));
    }

    @Override
    public boolean conflicts(IKeyConflictContext other) {
        return this == COMMAND || other == this || other == COMMAND;
    }
}
