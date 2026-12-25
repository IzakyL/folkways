package io.github.izakyl.folkways.core.work.support.walk;

import io.github.izakyl.folkways.core.base.GateAudio;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.FenceGateBlock;

final class GateSounds {
    private GateSounds() {
    }

    static SoundEvent sound(FenceGateBlock gate, boolean open) {
        return GateAudio.sound(gate, open);
    }
}
