package io.github.izakyl.folkways.vanilla.combat.weapon;

import java.util.Optional;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.item.HorseArmorItem;
import net.minecraft.world.item.ItemStack;

final class MountEquipment {
    private static final java.util.UUID CHARGE = java.util.UUID.nameUUIDFromBytes(
        "folkways_vanilla:mounted_charge".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    private MountEquipment() {
    }

    static void charge(AttributeInstance damage, double bonus) {
        damage.addTransientModifier(new AttributeModifier(CHARGE, "mounted_charge", bonus,
            AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    static void clearCharge(AttributeInstance damage) {
        damage.removeModifier(CHARGE);
    }

    static boolean setArmor(AbstractHorse horse, ItemStack stack) {
        return horse.getSlot(401).set(stack);
    }

    static boolean riderArmorSlot(EquipmentSlot slot) {
        return slot.getType() == EquipmentSlot.Type.ARMOR;
    }

    static Optional<EquipmentSlot> armorSlot() {
        return Optional.empty();
    }

    static ItemStack armor(AbstractHorse horse) {
        return horse.getSlot(401).get();
    }

    static boolean horseArmor(ItemStack stack) {
        return stack.getItem() instanceof HorseArmorItem;
    }
}
