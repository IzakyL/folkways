package io.github.izakyl.folkways.core.work.support.walk;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.FenceGateBlock;

final class GateSounds {
    private GateSounds() {
    }

    static SoundEvent sound(FenceGateBlock gate, boolean open) {
        var type = gate.type;
        return open ? type.fenceGateOpen() : type.fenceGateClose();
    }
}
