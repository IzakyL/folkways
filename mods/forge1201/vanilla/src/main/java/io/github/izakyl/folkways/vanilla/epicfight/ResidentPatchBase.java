package io.github.izakyl.folkways.vanilla.epicfight;

import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import yesman.epicfight.world.capabilities.entitypatch.Factions;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;

abstract class ResidentPatchBase extends HumanoidMobPatch<ResidentEntity> {
    ResidentPatchBase(ResidentEntity original) {
        super(Factions.VILLAGER);
    }

    public boolean uninitialized() {
        return !isInitialized();
    }

    abstract void beforeAnimationTick();

    @Override
    public void tick(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event) {
        beforeAnimationTick();
        super.tick(event);
    }
}
