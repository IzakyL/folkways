package io.github.izakyl.folkways.core.shell.storage.functionalfabric;

import com.koudesuk.functionalstorage.block.tile.CompactingDrawerTile;
import com.koudesuk.functionalstorage.block.tile.ControllableDrawerTile;
import com.koudesuk.functionalstorage.block.tile.ControllerExtensionTile;
import com.koudesuk.functionalstorage.block.tile.DrawerTile;
import com.koudesuk.functionalstorage.block.tile.SimpleCompactingDrawerTile;
import com.koudesuk.functionalstorage.block.tile.StorageControllerTile;
import com.koudesuk.functionalstorage.inventory.BigInventoryHandler;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.facility.api.control.PortIdentity;
import io.github.izakyl.folkways.core.shell.storage.CellPort;
import io.github.izakyl.folkways.core.shell.storage.ProxyPort;
import io.github.izakyl.folkways.core.shell.storage.StorageTraits;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

public final class FunctionalIntegration {

    private static final Set<String> SAFE_UTILITY = Set.of("collector_upgrade", "puller_upgrade", "pusher_upgrade",
        "redstone_upgrade");
    private static final Set<String> SAFE_STORAGE = Set.of("copper_upgrade", "gold_upgrade", "diamond_upgrade",
        "netherite_upgrade", "iron_downgrade", "max_storage_upgrade");

    private FunctionalIntegration() {
    }

    public static void install() {
        Ports.registerItem(PlatformIds.of("folkways_core", "functional"),
            Ports.SPECIFIC, FunctionalIntegration::at);
    }

    private static Optional<ItemPort> at(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof ControllableDrawerTile<?> tile)) {
            return Optional.empty();
        }
        WorldPos home = WorldPos.of(level, pos);
        if (tile instanceof StorageControllerTile || tile instanceof ControllerExtensionTile) {
            StorageControllerTile controller = tile instanceof StorageControllerTile own ? own : null;
            BlockPos linked = tile.getControllerPos();
            if (controller == null && linked != null && level.isLoaded(linked)
                && level.getBlockEntity(linked) instanceof StorageControllerTile found) {
                controller = found;
            }
            List<WorldPos> members = new ArrayList<>();
            if (controller != null) {
                for (long address : controller.getConnectedDrawers().getConnectedDrawers()) {
                    BlockPos member = BlockPos.of(address);
                    // Extensions are access points, not stores represented by another access point.
                    if (!level.isLoaded(member)
                        || !(level.getBlockEntity(member) instanceof ControllerExtensionTile)) {
                        members.add(WorldPos.of(level, member));
                    }
                }
            }
            return Optional.of(new ProxyPort(home, members, controller != null));
        }
        if (tile instanceof CompactingDrawerTile drawer) {
            return Optional.of(new CompactingPort(home, drawer.handler));
        }
        if (tile instanceof SimpleCompactingDrawerTile drawer) {
            return Optional.of(new CompactingPort(home, drawer.handler));
        }
        List<CellPort.Cell> cells = new ArrayList<>();
        if (tile instanceof DrawerTile drawer) {
            BigInventoryHandler inventory = drawer.getHandler();
            for (int slot = 0; slot < inventory.getStoredStacks().size(); slot++) {
                cells.add(cell(inventory, slot));
            }
        }
        return Optional.of(new CellPort(PortIdentity.block(home), cells, () -> traits(tile), false));
    }

    private static StorageTraits traits(ControllableDrawerTile<?> member) {
        if (!(member instanceof DrawerTile)) {
            return StorageTraits.unavailable("unsupported");
        }
        for (int kind = 0; kind < 2; kind++) {
            var upgrades = kind == 0 ? member.getUtilityUpgrades() : member.getStorageUpgrades();
            if (upgrades == null) {
                continue;
            }
            Set<String> safe = kind == 0 ? SAFE_UTILITY : SAFE_STORAGE;
            for (int slot = 0; slot < upgrades.getContainerSize(); slot++) {
                ItemStack upgrade = upgrades.getItem(slot);
                if (upgrade.isEmpty()) {
                    continue;
                }
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(upgrade.getItem());
                if (!id.getNamespace().equals("functionalstorage") || !safe.contains(id.getPath())) {
                    return StorageTraits.upgrade(upgrade);
                }
            }
        }
        return StorageTraits.PLAIN;
    }

    private static CellPort.Cell cell(BigInventoryHandler inventory, int slot) {
        return new CellPort.Cell() {
            @Override
            public ItemStack prototype() {
                return inventory.getResource(slot).toStack();
            }

            @Override
            public int count() {
                return inventory.getStoredStacks().get(slot).getAmount();
            }

            @Override
            public int limit(ItemStack stack) {
                return inventory.getSlotLimit(slot, ItemVariant.of(stack));
            }

            @Override
            public boolean accepts(ItemStack stack) {
                return inventory.isItemValid(slot, ItemVariant.of(stack));
            }

            @Override
            public boolean locked() {
                return inventory.isLocked();
            }

            @Override
            public void write(ItemStack prototype, int count) {
                // getStoredStacks() returns detached snapshots. Commit the exact difference
                // through the live slot so the drawer also receives its onFinalCommit callback.
                long delta = (long) count - count();
                if (delta == 0 || Transaction.isOpen()) {
                    return;
                }
                try (var transaction = Transaction.openOuter()) {
                    long moved = delta > 0
                        ? inventory.insertIntoSlot(slot, ItemVariant.of(prototype), delta, transaction)
                        : inventory.extractFromSlot(slot, inventory.getResource(slot), -delta, transaction);
                    if (moved == Math.abs(delta)) {
                        transaction.commit();
                    }
                }
            }
        };
    }
}
