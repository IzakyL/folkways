package io.github.izakyl.folkways.core.shell.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import net.minecraft.resources.ResourceLocation;

public final class GolemKindIds {

    public static final ResourceLocation METAL =
        PlatformIds.of("modulargolems", "metal_golem");
    public static final ResourceLocation HUMANOID =
        PlatformIds.of("modulargolems", "humanoid_golem");
    public static final ResourceLocation DOG =
        PlatformIds.of("modulargolems", "dog_golem");

    private GolemKindIds() {
    }
}
