package io.github.izakyl.folkways.core.base;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;

final class VanillaSlot {
    private VanillaSlot() {
    }

    static EquipmentSlot of(ItemStack stack) {
        Equipable equipable = Equipable.get(stack);
        return equipable == null ? EquipmentSlot.MAINHAND : equipable.getEquipmentSlot();
    }
}
