package io.github.izakyl.folkways.vanilla.person.walk;

import io.github.izakyl.folkways.vanilla.person.walk.mixin.GateTypeAccessor;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.FenceGateBlock;

final class GateSounds {
    private GateSounds() {
    }

    static SoundEvent sound(FenceGateBlock gate, boolean open) {
        var type = ((GateTypeAccessor) gate).folkways$woodType();
        return open ? type.fenceGateOpen() : type.fenceGateClose();
    }
}
