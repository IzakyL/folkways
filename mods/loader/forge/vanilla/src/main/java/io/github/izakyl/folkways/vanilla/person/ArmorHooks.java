package io.github.izakyl.folkways.vanilla.person;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.ForgeHooksClient;

final class ArmorHooks {
    private ArmorHooks() {
    }

    static Model getArmorModel(ResidentEntity resident, ItemStack stack, EquipmentSlot slot,
            HumanoidModel<ResidentEntity> original) {
        return ForgeHooksClient.getArmorModel(resident, stack, slot, original);
    }

    static String getArmorTexture(ResidentEntity resident, ItemStack stack, String fallback,
            EquipmentSlot slot, String type) {
        return ForgeHooksClient.getArmorTexture(resident, stack, fallback, slot, type);
    }
}
