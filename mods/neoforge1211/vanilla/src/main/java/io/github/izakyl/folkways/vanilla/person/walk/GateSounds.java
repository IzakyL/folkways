package io.github.izakyl.folkways.vanilla.person.walk;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.FenceGateBlock;

final class GateSounds {
    private GateSounds() {
    }

    static SoundEvent sound(FenceGateBlock gate, boolean open) {
        return open ? gate.openSound : gate.closeSound;
    }
}
