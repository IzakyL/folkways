package io.github.izakyl.folkways.core.shell.golems.resident;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.IEventBus;

public final class Golems {
    static final String REGISTER_GOALS = "m_8099_";

    private Golems() {
    }

    public static void install(IEventBus gameBus) {
        gameBus.addListener(EnrolledGolems::onCollectInventory);
        gameBus.addListener((LivingEvent.LivingTickEvent event) -> EnrolledGolems.tick(event.getEntity()));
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
