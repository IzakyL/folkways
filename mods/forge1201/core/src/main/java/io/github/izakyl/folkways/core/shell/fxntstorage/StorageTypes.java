package io.github.izakyl.folkways.core.shell.fxntstorage;

import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.shell.storage.NativeCells;
import io.github.izakyl.folkways.core.shell.storage.StorageTraits;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Optional;
import net.fxnt.fxntstorage.backpack.upgrade.UpgradeType;
import net.fxnt.fxntstorage.controller.StorageInterfaceEntity;
import net.fxnt.fxntstorage.simple_storage.SimpleStorageBoxEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

final class StorageTypes {
    private StorageTypes() {
    }

    static StorageTraits traits(SimpleStorageBoxEntity box) {
        return box.hasVoidUpgrade() ? StorageTraits.voiding(box.getFilterItem()) : StorageTraits.PLAIN;
    }

    static Optional<ItemPort> other(WorldPos home, BlockEntity entity, Block block) {
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        if (entity instanceof StorageInterfaceEntity || id.equals("fxntstorage:storage_interface_filtered")
            || id.equals("fxntstorage:passer_block") || id.equals("fxntstorage:smart_passer_block")) {
            return Optional.of(NativeCells.refused(home, "buffer"));
        }
        return Optional.empty();
    }

    static boolean preservesStorage(UpgradeType type) {
        return type == UpgradeType.JUKEBOX
            || type == UpgradeType.FALLDAMAGE || type == UpgradeType.HEALTH || type == UpgradeType.FLIGHT;
    }
}
