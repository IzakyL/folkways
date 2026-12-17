package io.github.izakyl.folkways.core.combat.api;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

final class ChargedAmmunition {
    private ChargedAmmunition() {
    }

    static List<ItemStack> read(ItemStack weapon) {
        if (!weapon.hasTag()) {
            return List.of();
        }
        return weapon.getTag().getList("ChargedProjectiles", Tag.TAG_COMPOUND)
            .stream().map(CompoundTag.class::cast).map(ItemStack::of).toList();
    }
}
