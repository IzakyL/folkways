package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.network.INetwork;
import com.refinedmods.refinedstorage.api.util.Action;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.Pull;
import io.github.izakyl.folkways.core.facility.api.control.Room;
import io.github.izakyl.folkways.core.facility.api.control.TransferResult;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class Transfers {

    private Transfers() {
    }

    static TransferResult take(ServerLevel level, BlockPos pos, INetwork storage,
                               List<Pull> requested, Predicate<ItemStack> allowed, boolean simulate) {
        Map<ItemSpec, Long> available = snapshot(storage);
        Map<ItemSpec, Long> wanted = new LinkedHashMap<>();
        for (Pull pull : requested) {
            long left = pull instanceof Pull.Exact exact ? exact.stack().getCount() : ((Pull.Matching) pull).count();
            for (var entry : available.entrySet()) {
                ItemSpec item = entry.getKey();
                if (!allowed.test(Goods.display(item))) {
                    continue;
                }
                boolean matches = pull instanceof Pull.Exact exact
                    ? item.equals(Goods.specOf(exact.stack()))
                    : Goods.matches(Goods.display(item), ((Pull.Matching) pull).spec());
                if (!matches) {
                    continue;
                }
                long count = Math.min(left, Math.max(0, entry.getValue() - wanted.getOrDefault(item, 0L)));
                if (count > 0) {
                    wanted.merge(item, count, Math::addExact);
                    left -= count;
                }
                if (left == 0) {
                    break;
                }
            }
            if (left > 0) {
                return refused(TransferResult.Why.NOTHING_TO_TAKE);
            }
        }
        for (var entry : wanted.entrySet()) {
            if (extract(storage, entry.getKey(), entry.getValue(), Action.SIMULATE) != entry.getValue()) {
                return refused(TransferResult.Why.NOTHING_TO_TAKE);
            }
        }
        return transfer(level, pos, storage, wanted, false, simulate);
    }

    static TransferResult put(ServerLevel level, BlockPos pos, INetwork storage,
                              List<ItemStack> goods, Room.Pool room, boolean simulate) {
        Map<ItemSpec, Long> wanted = new LinkedHashMap<>();
        for (ItemStack stack : goods) {
            if (!stack.isEmpty()) {
                wanted.merge(Goods.specOf(stack), (long) stack.getCount(), Math::addExact);
            }
        }
        long spent = 0;
        for (var entry : wanted.entrySet()) {
            long capacity = insert(storage, entry.getKey(), Long.MAX_VALUE, Action.SIMULATE);
            // Every earlier key may contend for this same pool. Unknown providers can accept a single key,
            // but cannot promise shared room for a multi-key batch.
            if (entry.getValue() > Math.max(0, capacity - spent)
                    || wanted.size() > 1 && entry.getValue() > room.items() - spent) {
                return refused(TransferResult.Why.NO_ROOM);
            }
            spent = Math.addExact(spent, entry.getValue());
        }
        return transfer(level, pos, storage, wanted, true, simulate);
    }

    private static TransferResult transfer(ServerLevel level, BlockPos pos, INetwork storage,
                                           Map<ItemSpec, Long> wanted, boolean insert, boolean simulate) {
        if (simulate) {
            return new TransferResult.Done(stacks(wanted));
        }
        var before = snapshot(storage);
        var expected = new LinkedHashMap<>(before);
        wanted.forEach((key, count) -> expected.merge(key, insert ? count : -count, Math::addExact));
        expected.values().removeIf(count -> count == 0);
        boolean acknowledged = true;
        try {
            for (var entry : wanted.entrySet()) {
                long count = insert ? insert(storage, entry.getKey(), entry.getValue(), Action.PERFORM)
                    : extract(storage, entry.getKey(), entry.getValue(), Action.PERFORM);
                if (count != entry.getValue()) {
                    acknowledged = false;
                    break;
                }
            }
        } catch (RuntimeException failure) {
            acknowledged = false;
        }
        if (!acknowledged || !expected.equals(snapshot(storage))) {
            boolean restored = compensate(storage, before);
            Ports.observe(level, WorldPos.of(level, pos), Rs2Devices.reason(
                restored ? "changed_transfer" : "failed_compensation"));
            Ports.changed(level, pos);
            return refused(TransferResult.Why.UNUSABLE);
        }
        Ports.changed(level, pos);
        return new TransferResult.Done(stacks(wanted));
    }

    private static boolean compensate(INetwork storage, Map<ItemSpec, Long> before) {
        var after = snapshot(storage);
        var keys = new LinkedHashSet<>(before.keySet());
        keys.addAll(after.keySet());
        var reversed = new ArrayList<>(keys);
        java.util.Collections.reverse(reversed);
        for (var key : reversed) {
            long delta = after.getOrDefault(key, 0L) - before.getOrDefault(key, 0L);
            try {
                if (delta > 0) {
                    extract(storage, key, delta, Action.PERFORM);
                } else if (delta < 0) {
                    insert(storage, key, -delta, Action.PERFORM);
                }
            } catch (RuntimeException failure) {
                return false;
            }
        }
        return before.equals(snapshot(storage));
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

    private static List<ItemStack> stacks(Map<ItemSpec, Long> goods) {
        List<ItemStack> stacks = new ArrayList<>();
        goods.forEach((key, amount) -> {
            long left = amount;
            while (left > 0) {
                int count = (int) Math.min(left, Goods.display(key).getMaxStackSize());
                stacks.add(Goods.display(key).copyWithCount(count));
                left -= count;
            }
        });
        return List.copyOf(stacks);
    }

    private static TransferResult refused(TransferResult.Why why) {
        return new TransferResult.Refused(why);
    }
}
