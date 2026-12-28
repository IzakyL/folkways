package io.github.izakyl.folkways.core.shell.tacz;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;

final class GunData {
    private GunData() {
    }

    static ItemSpec withData(Item item, CompoundTag data) {
        return ItemSpec.of(item).withComponents(data);
    }
}
