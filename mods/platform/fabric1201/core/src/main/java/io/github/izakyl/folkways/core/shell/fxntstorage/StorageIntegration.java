package io.github.izakyl.folkways.core.shell.fxntstorage;

import dev.siliconcarbidecube.fxntstorage_refabricated.backpacks.main.BackPackEntity;
import dev.siliconcarbidecube.fxntstorage_refabricated.containers.StorageBoxEntity;
import dev.siliconcarbidecube.fxntstorage_refabricated.controller.StorageControllerEntity;
import dev.siliconcarbidecube.fxntstorage_refabricated.controller.StorageInterfaceEntity;
import dev.siliconcarbidecube.fxntstorage_refabricated.passer.PasserEntity;
import dev.siliconcarbidecube.fxntstorage_refabricated.passer.PasserSmartEntity;
import dev.siliconcarbidecube.fxntstorage_refabricated.simple_storage.SimpleStorageBoxEntity;
import dev.siliconcarbidecube.fxntstorage_refabricated.util.Util;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.facility.api.control.PortIdentity;
import io.github.izakyl.folkways.core.shell.storage.CellPort;
import io.github.izakyl.folkways.core.shell.storage.NativeCells;
import io.github.izakyl.folkways.core.shell.storage.ProxyPort;
import io.github.izakyl.folkways.core.shell.storage.StorageTraits;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

public final class StorageIntegration {
    private StorageIntegration() {
    }

    public static void install() {
        Ports.registerItem(PlatformIds.of("folkways_core", "create_storage"),
            Ports.SPECIFIC, StorageIntegration::at);
    }

    private static Optional<ItemPort> at(ServerLevel level, BlockPos pos) {
        var entity = level.getBlockEntity(pos);
        WorldPos home = WorldPos.of(level, pos);
        if (entity instanceof StorageBoxEntity box) {
            var cells = slots(box, box.getContainerSize(), stack -> box.filterTest(level, stack));
            return Optional.of(new CellPort(PortIdentity.block(home), cells, () -> {
                if (box.voidUpgrade) return StorageTraits.voiding(ItemStack.EMPTY);
                return box.filtering.getFilter().isEmpty() ? StorageTraits.PLAIN : StorageTraits.unavailable("filtered");
            }, true));
        }
        if (entity instanceof SimpleStorageBoxEntity box) {
            SimpleCell cell = new SimpleCell(box);
            return Optional.of(new CellPort(PortIdentity.block(home), List.of(cell), cell::traits, false));
        }
        if (entity instanceof BackPackEntity pack) {
            var cells = slots(pack, pack.containerSlotCount, stack -> BackPackEntity.filterTest(level, stack));
            return Optional.of(new CellPort(PortIdentity.block(home), cells, () -> {
                for (int slot = Util.UPGRADE_SLOT_START_RANGE; slot < Util.UPGRADE_SLOT_END_RANGE; slot++) {
                    ItemStack upgrade = pack.getItem(slot);
                    if (!upgrade.isEmpty()) return StorageTraits.upgrade(upgrade);
                }
                return StorageTraits.PLAIN;
            }, true));
        }
        if (entity instanceof StorageControllerEntity controller) {
            var network = controller.storageNetwork;
            List<WorldPos> members = network == null ? List.of() : network.boxes.stream()
                .map(box -> WorldPos.of(level, box.blockPos)).toList();
            return Optional.of(new ProxyPort(home, members, !members.isEmpty(), Set.of(ItemPort.Operation.PUT)));
        }
        if (entity instanceof StorageInterfaceEntity || entity instanceof PasserEntity || entity instanceof PasserSmartEntity) {
            return Optional.of(NativeCells.refused(home, "buffer"));
        }
        return Optional.empty();
    }

    private static List<CellPort.Cell> slots(Container container, int size, Predicate<ItemStack> filter) {
        return IntStream.range(0, size).<CellPort.Cell>mapToObj(slot -> new Slot(container, slot, filter)).toList();
    }

    private record Slot(Container container, int index, Predicate<ItemStack> filter) implements CellPort.Cell {
        @Override
        public ItemStack prototype() {
            return container.getItem(index).copyWithCount(1);
        }

        @Override
        public int count() {
            return container.getItem(index).getCount();
        }

        @Override
        public int limit(ItemStack stack) {
            return Math.min(container.getMaxStackSize(), stack.getMaxStackSize());
        }

        @Override
        public boolean accepts(ItemStack stack) {
            return filter.test(stack) && container.canPlaceItem(index, stack);
        }

        @Override
        public void write(ItemStack prototype, int count) {
            container.setItem(index, prototype.copyWithCount(count));
            container.setChanged();
        }
    }

    // The simple box exposes a bulk slot and a one-stack input slot for the same filtered item.
    private record SimpleCell(SimpleStorageBoxEntity box) implements CellPort.Cell {
        StorageTraits traits() {
            ItemStack bulk = box.getItem(0);
            ItemStack input = box.getItem(1);
            if (!bulk.isEmpty() && !input.isEmpty() && !ItemStack.isSameItemSameTags(bulk, input)) {
                return StorageTraits.unavailable("buffer");
            }
            return box.hasVoidUpgrade() ? StorageTraits.voiding(box.getFilterItem()) : StorageTraits.PLAIN;
        }

        @Override
        public ItemStack prototype() {
            if (!box.getItem(0).isEmpty()) return box.getItem(0).copyWithCount(1);
            if (!box.getItem(1).isEmpty()) return box.getItem(1).copyWithCount(1);
            return box.getFilterItem().copyWithCount(1);
        }

        @Override
        public int count() {
            return box.getStoredAmount();
        }

        @Override
        public int limit(ItemStack stack) {
            int capacity = box.getMaxItemCapacity();
            return locked() ? capacity : capacity / 64 * stack.getMaxStackSize();
        }

        @Override
        public boolean accepts(ItemStack stack) {
            return box.filterTest(stack);
        }

        @Override
        public boolean locked() {
            return !box.getFilterItem().isEmpty();
        }

        @Override
        public void write(ItemStack prototype, int count) {
            if (!locked() && count > 0) box.setFilter(prototype);
            int bulk = Math.min(count, box.getMaxItemCapacity() - prototype.getMaxStackSize());
            box.getItems().set(0, prototype.copyWithCount(bulk));
            box.getItems().set(1, prototype.copyWithCount(count - bulk));
            box.setChanged();
        }
    }
}
