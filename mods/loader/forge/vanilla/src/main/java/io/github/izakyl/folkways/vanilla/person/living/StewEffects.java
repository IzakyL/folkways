package io.github.izakyl.folkways.vanilla.person.living;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SuspiciousStewItem;
import net.minecraftforge.common.ForgeHooks;

final class StewEffects {
    private StewEffects() {
    }

    static boolean safe(ItemStack stack) {
        if (!(stack.getItem() instanceof SuspiciousStewItem) || !stack.hasTag()) {
            return true;
        }
        for (Tag tag : stack.getTag().getList(SuspiciousStewItem.EFFECTS_TAG, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) tag;
            MobEffect effect = ForgeHooks.loadMobEffect(entry, "forge:effect_id",
                MobEffect.byId(entry.getInt(SuspiciousStewItem.EFFECT_ID_TAG)));
            if (effect != null && effect.getCategory() == MobEffectCategory.HARMFUL) {
                return false;
            }
        }
        return true;
    }
}
