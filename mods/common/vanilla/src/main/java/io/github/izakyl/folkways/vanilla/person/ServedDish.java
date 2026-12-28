package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.resident.api.Doing;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The item a serving names: a Doing says what it serves by the item's name, as its {@code about}. */
final class ServedDish {
    private static volatile Map<String, Item> byName;

    private ServedDish() {
    }

    static Optional<ItemStack> of(Doing doing) {
        return doing.about().map(name -> names().get(name)).map(ItemStack::new);
    }

    private static Map<String, Item> names() {
        Map<String, Item> names = byName;
        if (names == null) {
            names = new HashMap<>();
            for (Item item : BuiltInRegistries.ITEM) {
                names.putIfAbsent(item.getDescriptionId(), item);
            }
            byName = names;
        }
        return names;
    }
}
