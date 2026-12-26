package io.github.izakyl.folkways.vanilla.combat;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Spider;

/** Vanilla's everyday hostility policy; neutral monsters must choose hostility themselves. */
public final class Threats {

    private Threats() {
    }

    static boolean potential(Mob mob) {
        return mob instanceof Enemy || mob.getType().is(CombatTags.PATROL_TARGETS);
    }

    public static boolean hostile(Mob mob, LivingEntity resident) {
        return mob != resident
            && potential(mob)
            && !mob.getType().is(CombatTags.IGNORED)
            && mob.isAlive()
            && !mob.isRemoved()
            && Bodies.of(mob).flatMap(body -> body.colonyId()).isEmpty()
            && (resident == null || !mob.isAlliedTo(resident))
            && (!(mob instanceof Spider)
            || mob.getLightLevelDependentMagicValue() < .5F
            || mob.getTarget() != null && mob.getTarget().isAlive())
            && (!(mob instanceof NeutralMob neutral) || resident != null && (mob.getTarget() == resident || neutral.isAngryAt(resident)));
    }
}
