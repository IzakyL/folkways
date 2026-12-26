package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import io.github.izakyl.folkways.vanilla.combat.weapon.MountGear;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

public final class PatrolPlugin {

    private PatrolPlugin() {
    }

    public static void install(IEventBus modBus) {
        PatrolCombat.install();
        modBus.addListener(Declaring.class, PatrolContent::declare);
        modBus.addListener(Registering.class, PatrolContent::enroll);
        WorldEvents.afterTick(Wards::refresh);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> Wards.clear());
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent event) ->
            PatrolCombat.damage(event.getEntity(), event.getSource().getEntity(), event.getAmount(), event::setAmount));
        MountGear.listen();
    }
}
