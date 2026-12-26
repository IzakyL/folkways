package io.github.izakyl.folkways.core.base;

import static org.junit.Assert.assertEquals;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.BeforeClass;
import org.junit.Test;

public class EquipmentSlotTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void armorAndWearableBlocksDeclareTheirOwnSlots() {
        assertEquals(EquipmentSlot.FEET, GameRuntime.wornAt(new ItemStack(Items.IRON_BOOTS)));
        assertEquals(EquipmentSlot.HEAD, GameRuntime.wornAt(new ItemStack(Items.CARVED_PUMPKIN)));
    }

    @Test
    public void ordinaryItemsDefaultToTheMainHand() {
        assertEquals(EquipmentSlot.MAINHAND, GameRuntime.wornAt(new ItemStack(Items.STICK)));
        assertEquals(EquipmentSlot.MAINHAND, GameRuntime.wornAt(ItemStack.EMPTY));
    }
}
