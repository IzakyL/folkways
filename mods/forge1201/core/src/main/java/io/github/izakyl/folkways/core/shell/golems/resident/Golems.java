package io.github.izakyl.folkways.core.shell.golems.resident;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

public final class Golems {
    static final String REGISTER_GOALS = "m_8099_";

    private Golems() {
    }

    public static void install() {
        MinecraftForge.EVENT_BUS.addListener(EnrolledGolems::onCollectInventory);
        EnrolledGolems.listen();
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract event) -> {
            if (EnrolledGolems.blocksCommand(event.getTarget(), event.getItemStack())) {
                event.setCanceled(true);
            }
        });
    }
}
