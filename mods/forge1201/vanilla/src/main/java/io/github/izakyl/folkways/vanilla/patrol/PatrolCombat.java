package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

public final class PatrolCombat {
    private PatrolCombat() { }

    @SubscribeEvent
    public static void damage(LivingHurtEvent event) {
        if (event.getEntity() instanceof Enemy && event.getSource().getEntity() != null) {
            Bodies.of(event.getSource().getEntity()).ifPresent(body ->
                event.setAmount((float) (event.getAmount() * (1 + body.effects().value(PatrolContent.DAMAGE)))));
        }
        if (event.getSource().getEntity() instanceof Enemy) {
            Bodies.of(event.getEntity()).ifPresent(body ->
                event.setAmount((float) (event.getAmount() * (1 - body.effects().value(PatrolContent.DEFENCE)))));
        }
    }
}
