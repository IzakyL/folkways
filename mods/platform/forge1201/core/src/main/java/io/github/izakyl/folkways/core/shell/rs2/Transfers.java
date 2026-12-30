package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.network.INetwork;
import com.refinedmods.refinedstorage.api.util.Action;
import io.github.izakyl.folkways.core.facility.api.control.Pull;
import io.github.izakyl.folkways.core.facility.api.control.Room;
import io.github.izakyl.folkways.core.facility.api.control.TransferResult;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class Transfers extends TransferBatch<ItemSpec, ItemSpec> {
    private final INetwork storage;

    private Transfers(INetwork storage) {
        super(ItemSpec.class, false);
        this.storage = storage;
    }

    static TransferResult take(ServerLevel level, BlockPos pos, INetwork storage,
                               List<Pull> requested, Predicate<ItemStack> allowed, boolean simulate) {
        return new Transfers(storage).take(level, pos, requested,
            item -> allowed.test(Goods.display(item)), simulate);
    }

    static TransferResult put(ServerLevel level, BlockPos pos, INetwork storage,
                              List<ItemStack> goods, Room.Pool room, boolean simulate) {
        return new Transfers(storage).put(level, pos, goods, room, simulate);
    }

    @Override
    ItemSpec key(ItemStack stack) {
        return Goods.specOf(stack);
    }

    @Override
    ItemStack stack(ItemSpec item, int count) {
        return Goods.display(item).copyWithCount(count);
    }

    @Override
    long insert(ItemSpec resource, long count, boolean simulate) {
        return insert(storage, resource, count, simulate ? Action.SIMULATE : Action.PERFORM);
    }

    @Override
    long extract(ItemSpec resource, long count, boolean simulate) {
        return extract(storage, resource, count, simulate ? Action.SIMULATE : Action.PERFORM);
    }

    @Override
    Map<ItemSpec, Long> snapshot() {
        return snapshot(storage);
    }

    static Map<ItemSpec, Long> snapshot(INetwork network) {
        Map<ItemSpec, Long> contents = new LinkedHashMap<>();
        for (var entry : network.getItemStorageCache().getList().getStacks()) {
            ItemStack stack = entry.getStack();
            if (!stack.isEmpty()) {
                contents.merge(Goods.specOf(stack), (long) stack.getCount(), Math::addExact);
            }
        }
        return contents;
    }

    static long insert(INetwork network, ItemSpec item, long count, Action action) {
        int amount = (int) Math.min(Integer.MAX_VALUE, count);
        ItemStack rest = network.insertItem(Goods.display(item), amount, action);
        return amount - (long) rest.getCount();
    }

    static long extract(INetwork network, ItemSpec item, long count, Action action) {
        int amount = (int) Math.min(Integer.MAX_VALUE, count);
        return network.extractItem(Goods.display(item), amount, action).getCount();
    }
}
