package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.world.api.WorldEvents;
import io.github.izakyl.folkways.vanilla.combat.weapon.MountGear;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;

public final class PatrolPlugin {

    private PatrolPlugin() {
    }

    public static void install(IEventBus modBus) {
        PatrolCombat.install();
        modBus.addListener(PatrolContent::declare);
        modBus.addListener(PatrolContent::enroll);
        WorldEvents.afterTick(Wards::refresh);
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> Wards.clear());
        MinecraftForge.EVENT_BUS.addListener((LivingHurtEvent event) ->
            PatrolCombat.damage(event.getEntity(), event.getSource().getEntity(), event.getAmount(), event::setAmount));
        MountGear.listen();
    }
}
