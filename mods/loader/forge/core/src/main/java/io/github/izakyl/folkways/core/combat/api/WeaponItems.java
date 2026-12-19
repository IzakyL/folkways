package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.Tags;

final class WeaponItems {
    private WeaponItems() {
    }

    static ItemSpec melee() {
        return ItemSpec.anyOf(List.of(ItemSpec.of(ItemTags.SWORDS), ItemSpec.of(ItemTags.AXES),
            ItemSpec.of(Tags.Items.TOOLS_TRIDENTS)));
    }

    static List<ItemStack> charged(ItemStack weapon) {
        if (!weapon.hasTag()) {
            return List.of();
        }
        return weapon.getTag().getList("ChargedProjectiles", Tag.TAG_COMPOUND)
            .stream().map(CompoundTag.class::cast).map(ItemStack::of).toList();
    }
}
