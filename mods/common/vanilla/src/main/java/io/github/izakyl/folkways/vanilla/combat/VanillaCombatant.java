package io.github.izakyl.folkways.vanilla.combat;

import io.github.izakyl.folkways.core.combat.weapon.api.ArmedCombatant;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.vanilla.combat.weapon.ResidentMounts;
import io.github.izakyl.folkways.vanilla.person.fear.FearContent;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/** What Vanilla adds to Core's combat: mounts, threats, pets and fear. */
public final class VanillaCombatant extends ArmedCombatant {

    @Override
    public boolean freeToCommand(Mob mob) {
        return super.freeToCommand(mob) || ResidentMounts.riding(mob);
    }

    @Override
    public boolean hostile(Mob foe, LivingEntity resident) {
        return Threats.hostile(foe, resident);
    }

    @Override
    public boolean hostile(Mob foe) {
        return Threats.hostile(foe, foe.getTarget());
    }

    @Override
    public boolean colonyPet(Entity entity, UUID colony) {
        return LivingContent.colonyPet(entity, colony);
    }

    @Override
    public boolean fleeing(Body body) {
        return body.doing()
            .filter(doing -> doing.toward().orElse(doing.what()).equals(FearContent.FLEEING))
            .isPresent();
    }
}
