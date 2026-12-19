package io.github.izakyl.folkways.core.combat.api;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;

public final class Panic {
    public static final TagKey<DamageType> CAUSES = DamageTypeTags.PANIC_CAUSES;

    private Panic() {
    }
}
