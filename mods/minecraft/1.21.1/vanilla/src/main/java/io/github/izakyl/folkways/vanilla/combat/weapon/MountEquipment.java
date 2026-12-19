package io.github.izakyl.folkways.vanilla.combat.weapon;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.item.AnimalArmorItem;
import net.minecraft.world.item.ItemStack;

final class MountEquipment {
    private static final ResourceLocation CHARGE = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "mounted_charge");

    private MountEquipment() {
    }

    static void charge(AttributeInstance damage, double bonus) {
        damage.addTransientModifier(new AttributeModifier(CHARGE, bonus,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    static void clearCharge(AttributeInstance damage) {
        damage.removeModifier(CHARGE);
    }

    static boolean setArmor(AbstractHorse horse, ItemStack stack) {
        horse.setItemSlot(EquipmentSlot.BODY, stack);
        return true;
    }

    static boolean riderArmorSlot(EquipmentSlot slot) {
        return slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
    }

    static Optional<EquipmentSlot> armorSlot() {
        return Optional.of(EquipmentSlot.BODY);
    }

    static ItemStack armor(AbstractHorse horse) {
        return horse.getItemBySlot(EquipmentSlot.BODY);
    }

    static boolean horseArmor(ItemStack stack) {
        return stack.getItem() instanceof AnimalArmorItem armor
            && armor.getBodyType() == AnimalArmorItem.BodyType.EQUESTRIAN;
    }
}
