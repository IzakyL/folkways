package io.github.izakyl.folkways.core.front.ui.screen;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

/** All a window on one level shows: its access list and, for residents, their groups and the colony, its settings. */
public final class LevelTag {
    static final String SETTINGS = "settings";
    static final String COLONY = "colony_name";

    private LevelTag() {
    }

    public static CompoundTag of(MinecraftServer server, Colony colony, UUID scope, boolean facilities) {
        CompoundTag tag = AccessPanel.tag(server, colony, scope, facilities);
        tag.put(COLONY, Pages.text(server.registryAccess(), Charters.title(server, Charters.of(server, colony))));
        if (!facilities) {
            CompoundTag settings = LevelSettings.tag(colony, scope);
            settings.put("profiles", LevelSettings.profiles(colony));
            tag.put(SETTINGS, settings);
        }
        return tag;
    }
}
