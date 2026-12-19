package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ForgeSites;
import io.github.izakyl.folkways.core.item.api.Containers;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

// One synchronous operation. Never retain slot references across navigation or a server tick.
final class Supplies {
    record Slot(Container store, int index) {
        ItemStack stack() {
            return store.getItem(index);
        }

        ItemStack take() {
            var taken = store.removeItem(index, 1);
            store.setChanged();
            return taken;
        }
    }

    private final List<Container> stores = new ArrayList<>();
    final List<Slot> slots = new ArrayList<>();

    Supplies(ServerLevel level, Colony colony, BlockPos site) {
        var sites = new ForgeSites(colony);
        for (BlockPos pos : sites.chests()) {
            if (site.distSqr(pos) > 16 || !sites.target(pos).isEmpty() || !sites.hasStorage(level, pos)
                    || !(level.getBlockEntity(pos) instanceof Container store) || !Containers.known(store)) {
                continue;
            }
            stores.add(store);
            for (int i = 0; i < store.getContainerSize(); i++) {
                if (!store.getItem(i).isEmpty()) {
                    slots.add(new Slot(store, i));
                }
            }
        }
    }

    @Nullable
    Slot first(Predicate<ItemStack> accepts) {
        for (Slot slot : slots) {
            if (accepts.test(slot.stack())) {
                return slot;
            }
        }
        return null;
    }

    void returnItem(ServerLevel level, BlockPos pos, ItemStack stack) {
        for (Container store : stores) {
            if (stack.isEmpty()) {
                return;
            }
            stack = Containers.insert(store, stack);
        }
        if (!stack.isEmpty()) {
            Block.popResource(level, pos.above(), stack);
        }
    }
}
