package io.github.izakyl.folkways.vanilla.epicfight;

import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import yesman.epicfight.world.capabilities.entitypatch.Factions;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;

abstract class ResidentPatchBase extends HumanoidMobPatch<ResidentEntity> {
    ResidentPatchBase(ResidentEntity original) {
        super(original, Factions.VILLAGER);
    }

    abstract void beforeAnimationTick();

    @Override
    public void preTick() {
        beforeAnimationTick();
        super.preTick();
    }
}
