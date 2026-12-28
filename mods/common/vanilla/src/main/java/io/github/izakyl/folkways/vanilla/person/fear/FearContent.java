package io.github.izakyl.folkways.vanilla.person.fear;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import net.minecraft.resources.ResourceLocation;

public final class FearContent {

    public static final ResourceLocation FLEEING = PlatformIds.of("folkways_vanilla", "fleeing");

    public static final ResourceLocation ID =
        PlatformIds.of("folkways_vanilla", "fear");

    public static void declare(Declaring declaring) {
        FearPresence fear = new FearPresence();
        declaring.urges(ID, fear::urges);
    }

}
