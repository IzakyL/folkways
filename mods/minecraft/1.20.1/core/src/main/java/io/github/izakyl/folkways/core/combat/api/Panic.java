package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;

public final class Panic {
    public static final TagKey<DamageType> CAUSES = TagKey.create(
        Registries.DAMAGE_TYPE, new ResourceLocation(FolkwaysCoreMod.CORE_ID, "panic_causes"));

    private Panic() {
    }
}
