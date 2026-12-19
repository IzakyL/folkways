package io.github.izakyl.folkways.core.shell.golems.resident;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class Golems {
    static final String REGISTER_GOALS = "registerGoals";

    private Golems() {
    }

    public static void install() {
        NeoForge.EVENT_BUS.addListener(EnrolledGolems::onCollectInventory);
        EnrolledGolems.listen();
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract event) -> {
            if (EnrolledGolems.blocksCommand(event.getTarget(), event.getItemStack())) {
                event.setCanceled(true);
            }
        });
    }
}
