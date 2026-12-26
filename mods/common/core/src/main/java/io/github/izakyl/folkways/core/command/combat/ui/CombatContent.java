package io.github.izakyl.folkways.core.command.combat.ui;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import net.minecraft.resources.ResourceLocation;

/** Registers the RTS mode and its tool. */
public final class CombatContent {
    public static final ResourceLocation ID = PlatformIds.of("folkways_core", "combat");
    public static final ResourceLocation MODE = PlatformIds.of("folkways_core", "rts");

    private CombatContent() {
    }

    public static void register(RegisteringUi event) {
        ResourceLocation icon = PlatformIds.vanilla("iron_sword");
        event.mode(new OverheadTools.Mode(MODE, "folkways.overhead.mode.rts", icon));
        event.tool(new OverheadTools.Tool(ID, MODE, "folkways.overhead.mode.rts", icon));
    }
}
