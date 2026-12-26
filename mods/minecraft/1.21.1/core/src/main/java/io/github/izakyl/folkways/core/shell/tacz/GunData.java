package io.github.izakyl.folkways.core.shell.tacz;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.CustomData;

final class GunData {
    private GunData() {
    }

    static ItemSpec withData(Item item, CompoundTag data) {
        return ItemSpec.of(item).withComponents(DataComponentMap.builder()
            .set(DataComponents.CUSTOM_DATA, CustomData.of(data)).build());
    }
}
