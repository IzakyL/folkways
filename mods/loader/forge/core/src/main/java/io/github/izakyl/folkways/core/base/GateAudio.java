package io.github.izakyl.folkways.core.base;

import io.github.izakyl.folkways.core.mixin.FenceGateSounds;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.FenceGateBlock;

public final class GateAudio {
    private GateAudio() {
    }

    public static SoundEvent sound(FenceGateBlock gate, boolean open) {
        FenceGateSounds sounds = (FenceGateSounds) gate;
        return open ? sounds.folkways$openSound() : sounds.folkways$closeSound();
    }
}
