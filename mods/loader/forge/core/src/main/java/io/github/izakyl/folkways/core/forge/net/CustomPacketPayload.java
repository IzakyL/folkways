package io.github.izakyl.folkways.core.forge.net;

import net.minecraft.resources.ResourceLocation;

public interface CustomPacketPayload {
    record Type<T extends CustomPacketPayload>(ResourceLocation id) {}

    Type<? extends CustomPacketPayload> type();
}
