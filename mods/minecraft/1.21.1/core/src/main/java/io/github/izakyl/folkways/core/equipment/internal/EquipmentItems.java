package io.github.izakyl.folkways.core.equipment.internal;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;

final class EquipmentItems {
    private EquipmentItems() {
    }

    static Optional<ItemSpec> read(HolderLookup.Provider registries, Tag items) {
        return ItemSpec.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), items).result();
    }

    static Component name(HolderLookup.Provider registries, ItemStack display) {
        return JukeboxSong.fromStack(registries, display)
            .<Component>map(song -> song.value().description()).orElseGet(display::getHoverName);
    }
}
