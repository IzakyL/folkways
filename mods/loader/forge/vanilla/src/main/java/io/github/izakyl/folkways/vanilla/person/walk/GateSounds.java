package io.github.izakyl.folkways.vanilla.person.walk;

import io.github.izakyl.folkways.core.mixin.FenceGateSounds;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.FenceGateBlock;

final class GateSounds {
    private GateSounds() {
    }

    static SoundEvent sound(FenceGateBlock gate, boolean open) {
        FenceGateSounds sounds = (FenceGateSounds) gate;
        return open ? sounds.folkways$openSound() : sounds.folkways$closeSound();
    }
}
