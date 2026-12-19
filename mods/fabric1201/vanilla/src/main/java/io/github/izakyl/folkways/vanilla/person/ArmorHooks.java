package io.github.izakyl.folkways.vanilla.person;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

final class ArmorHooks {
    private ArmorHooks() {
    }

    static Model getArmorModel(ResidentEntity resident, ItemStack stack, EquipmentSlot slot,
            HumanoidModel<ResidentEntity> original) {
        return original;
    }

    static String getArmorTexture(ResidentEntity resident, ItemStack stack, String fallback,
            EquipmentSlot slot, String type) {
        return fallback;
    }
}
