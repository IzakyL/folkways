package io.github.izakyl.folkways.core.shell.golems.resident;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class Golems {
    static final String REGISTER_GOALS = "registerGoals";

    private Golems() {
    }

    public static void install(IEventBus gameBus) {
        gameBus.addListener(EnrolledGolems::onCollectInventory);
        gameBus.addListener((EntityTickEvent.Post event) -> EnrolledGolems.tick(event.getEntity()));
        gameBus.addListener((PlayerInteractEvent.EntityInteract event) -> {
            if (EnrolledGolems.blocksCommand(event.getTarget(), event.getItemStack())) {
                event.setCanceled(true);
            }
        });
        gameBus.addListener((EntityJoinLevelEvent event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                EnrolledGolems.onJoinLevel(level, event.getEntity());
            }
        });
        gameBus.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                EnrolledGolems.onLeaveLevel(level, event.getEntity());
            }
        });
    }
}
