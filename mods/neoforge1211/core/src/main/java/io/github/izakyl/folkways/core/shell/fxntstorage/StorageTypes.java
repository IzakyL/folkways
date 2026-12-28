package io.github.izakyl.folkways.core.shell.fxntstorage;

import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.facility.api.control.PortIdentity;
import io.github.izakyl.folkways.core.shell.storage.CellPort;
import io.github.izakyl.folkways.core.shell.storage.ItemHandlers;
import io.github.izakyl.folkways.core.shell.storage.NativeCells;
import io.github.izakyl.folkways.core.shell.storage.StorageTraits;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Optional;
import java.util.stream.IntStream;
import net.fxnt.fxntstorage.backpack.upgrade.UpgradeType;
import net.fxnt.fxntstorage.controller.StorageInterfaceEntity;
import net.fxnt.fxntstorage.reserve_storage.ReserveStorageBox;
import net.fxnt.fxntstorage.reserve_storage.ReserveStorageBoxEntity;
import net.fxnt.fxntstorage.simple_storage.SimpleStorageBoxEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

final class StorageTypes {
    private StorageTypes() {
    }

    static StorageTraits traits(SimpleStorageBoxEntity box) {
        if (box.hasVoidUpgrade()) {
            return StorageTraits.voiding(box.getFilterItem());
        }
        if (!box.hasCompactingUpgrade()) {
            return StorageTraits.PLAIN;
        }
        var chain = box.compactingChain;
        if (chain != null && chain.tiers() > 1) {
            return StorageTraits.compacting(chain.t0().getDefaultInstance(), chain.t1().getDefaultInstance());
        }
        return StorageTraits.compacting();
    }

    static Optional<ItemPort> other(WorldPos home, BlockEntity entity, Block block) {
        if (entity instanceof ReserveStorageBoxEntity box) {
            var cells = IntStream.range(0, ReserveStorageBoxEntity.getGhostSlotOffset())
                .mapToObj(slot -> ItemHandlers.cell(box.getItemHandler(), slot, 1)).toList();
            return Optional.of(new CellPort(PortIdentity.block(home), cells, () ->
                box.getBlockState().getValue(ReserveStorageBox.VOID_UPGRADE)
                    ? StorageTraits.voiding(ItemStack.EMPTY) : StorageTraits.PLAIN, true));
        }
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        if (entity instanceof StorageInterfaceEntity || id.equals("fxntstorage:storage_interface_filtered")
            || id.equals("fxntstorage:passer_block") || id.equals("fxntstorage:smart_passer_block")) {
            return Optional.of(NativeCells.refused(home, "buffer"));
        }
        return Optional.empty();
    }

    static boolean preservesStorage(UpgradeType type) {
        return type == UpgradeType.CRAFTING || type == UpgradeType.JUKEBOX
            || type == UpgradeType.FALLDAMAGE || type == UpgradeType.HEALTH || type == UpgradeType.FLIGHT;
    }
}
