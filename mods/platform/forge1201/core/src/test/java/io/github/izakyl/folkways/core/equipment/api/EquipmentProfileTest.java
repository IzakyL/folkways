package io.github.izakyl.folkways.core.equipment.api;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

import static org.junit.Assert.*;

public class EquipmentProfileTest {
    @Test
    public void deletingAnAccessoryOnlyRemovesItsOwnContents() {
        var slot = ResourceLocation.tryParse("curios:back/0");
        var bag = EquipmentProfile.Entry.slotted(slot,
            ItemSpec.of(ResourceLocation.tryParse("sophisticatedbackpacks:backpack")));
        var bread = ItemSpec.of(ResourceLocation.tryParse("minecraft:bread"));
        var food = EquipmentProfile.Entry.carried(bread, 8, 2);
        var spare = EquipmentProfile.Entry.carried(bread, 32, 8).under(bag.id());
        var profile = new EquipmentProfile(UUID.randomUUID(), "Travel", List.of(bag, food, spare));

        assertEquals(bag, profile.in(slot).orElseThrow());
        assertEquals(List.of(food), profile.carried());
        assertEquals(List.of(food), profile.with(List.of(food, spare)).entries());
        assertThrows(IllegalArgumentException.class, () ->
            profile.with(List.of(bag, EquipmentProfile.Entry.slotted(slot, bag.items()))));
    }
}
