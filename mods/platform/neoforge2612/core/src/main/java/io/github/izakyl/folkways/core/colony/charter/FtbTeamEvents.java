package io.github.izakyl.folkways.core.colony.charter;

import dev.ftb.mods.ftbteams.api.neoforge.FTBTeamsEvent;
import net.neoforged.neoforge.common.NeoForge;

// FTB Teams 26 posts party changes on the game bus instead of Architectury.
final class FtbTeamEvents {

    private FtbTeamEvents() {
    }

    static void listen(Runnable settle) {
        NeoForge.EVENT_BUS.addListener(FTBTeamsEvent.PlayerJoinedPartyTeam.class, event -> settle.run());
        NeoForge.EVENT_BUS.addListener(FTBTeamsEvent.PlayerLeftPartyTeam.class, event -> settle.run());
        NeoForge.EVENT_BUS.addListener(FTBTeamsEvent.PlayerTransferredOwnership.class, event -> settle.run());
        NeoForge.EVENT_BUS.addListener(FTBTeamsEvent.TeamDeleted.class, event -> settle.run());
    }
}
