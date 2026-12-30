package io.github.izakyl.folkways.core.base.net;

import net.minecraft.resources.ResourceLocation;

/** The typed payload contract used by common code before Minecraft introduced it in vanilla. */
public interface PlayPayload {
    record Type<T extends PlayPayload>(ResourceLocation id) {}

    Type<? extends PlayPayload> type();
}
