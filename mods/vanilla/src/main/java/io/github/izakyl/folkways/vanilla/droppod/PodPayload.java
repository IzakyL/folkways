package io.github.izakyl.folkways.vanilla.droppod;

import net.minecraft.nbt.CompoundTag;

public sealed interface PodPayload permits PodPayload.Crew, PodPayload.Supply {
    record Crew() implements PodPayload {
    }

    record Supply(CompoundTag arguments) implements PodPayload {
        public Supply {
            arguments = arguments.copy();
        }
    }
}
