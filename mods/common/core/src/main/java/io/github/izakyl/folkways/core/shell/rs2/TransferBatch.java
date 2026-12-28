package io.github.izakyl.folkways.core.shell.rs2;

import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.Pull;
import io.github.izakyl.folkways.core.facility.api.control.Room;
import io.github.izakyl.folkways.core.facility.api.control.TransferResult;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.shell.crafting.InsertionReceipts;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Plan item movement against a full network snapshot, including non-item resources in rollback. */
abstract class TransferBatch<K, I extends K> {
    private final Class<I> items;
    private final boolean trackCrafting;

    TransferBatch(Class<I> items, boolean trackCrafting) {
        this.items = items;
        this.trackCrafting = trackCrafting;
    }

    abstract Map<K, Long> snapshot();

    abstract I key(ItemStack stack);

    abstract ItemStack stack(I item, int count);

    abstract long insert(K resource, long count, boolean simulate);

    abstract long extract(K resource, long count, boolean simulate);

    final TransferResult take(ServerLevel level, BlockPos pos,
            List<Pull> requested, Predicate<I> allowed, boolean simulate) {
        Map<K, Long> available = snapshot();
        Map<I, Long> wanted = new LinkedHashMap<>();
        for (Pull pull : requested) {
            long left = pull instanceof Pull.Exact exact ? exact.stack().getCount() : ((Pull.Matching) pull).count();
            for (var entry : available.entrySet()) {
                if (!items.isInstance(entry.getKey())) {
                    continue;
                }
                I item = items.cast(entry.getKey());
                if (!allowed.test(item)) {
                    continue;
                }
                boolean matches = pull instanceof Pull.Exact exact
                    ? item.equals(key(exact.stack()))
                    : Goods.matches(stack(item, 1), ((Pull.Matching) pull).spec());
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
            if (extract(entry.getKey(), entry.getValue(), true) != entry.getValue()) {
                return refused(TransferResult.Why.NOTHING_TO_TAKE);
            }
        }
        return transfer(level, pos, wanted, false, simulate);
    }

    final TransferResult put(ServerLevel level, BlockPos pos,
            List<ItemStack> goods, Room.Pool room, boolean simulate) {
        Map<I, Long> wanted = new LinkedHashMap<>();
        for (ItemStack stack : goods) {
            if (!stack.isEmpty()) {
                wanted.merge(key(stack), (long) stack.getCount(), Math::addExact);
            }
        }
        long spent = 0;
        for (var entry : wanted.entrySet()) {
            long capacity = insert(entry.getKey(), Long.MAX_VALUE, true);
            // Every earlier key may contend for this same pool. Unknown providers can accept a single key,
            // but cannot promise shared room for a multi-key batch.
            if (entry.getValue() > Math.max(0, capacity - spent)
                    || wanted.size() > 1 && entry.getValue() > room.items() - spent) {
                return refused(TransferResult.Why.NO_ROOM);
            }
            spent = Math.addExact(spent, entry.getValue());
        }
        return transfer(level, pos, wanted, true, simulate);
    }

    private TransferResult transfer(ServerLevel level, BlockPos pos,
            Map<I, Long> wanted, boolean insert, boolean simulate) {
        if (simulate) {
            return new TransferResult.Done(stacks(wanted));
        }
        try (var receipts = trackCrafting ? new InsertionReceipts() : null) {
            var before = snapshot();
            var expected = new LinkedHashMap<>(before);
            wanted.forEach((key, count) -> expected.merge(key, insert ? count : -count, Math::addExact));
            expected.values().removeIf(count -> count == 0);
            boolean acknowledged = true;
            try {
                for (var entry : wanted.entrySet()) {
                    long count = insert ? insert(entry.getKey(), entry.getValue(), false)
                        : extract(entry.getKey(), entry.getValue(), false);
                    if (count != entry.getValue()) {
                        acknowledged = false;
                        break;
                    }
                }
            } catch (RuntimeException failure) {
                acknowledged = false;
            }
            if (insert && receipts != null) {
                wanted.forEach((key, count) -> expected.merge(key, -receipts.count(key), Math::addExact));
                expected.values().removeIf(count -> count == 0);
            }
            if (!acknowledged || !expected.equals(snapshot())) {
                boolean restored = compensate(before);
                Ports.observe(level, WorldPos.of(level, pos), Rs2Devices.reason(
                    restored ? "changed_transfer" : "failed_compensation"));
                Ports.changed(level, pos);
                return refused(TransferResult.Why.UNUSABLE);
            }
            Ports.changed(level, pos);
            return new TransferResult.Done(stacks(wanted));
        }
    }

    private boolean compensate(Map<K, Long> before) {
        var after = snapshot();
        var keys = new LinkedHashSet<>(before.keySet());
        keys.addAll(after.keySet());
        var reversed = new ArrayList<>(keys);
        Collections.reverse(reversed);
        for (var key : reversed) {
            long delta = after.getOrDefault(key, 0L) - before.getOrDefault(key, 0L);
            try {
                if (delta > 0) {
                    extract(key, delta, false);
                } else if (delta < 0) {
                    insert(key, -delta, false);
                }
            } catch (RuntimeException failure) {
                return false;
            }
        }
        return before.equals(snapshot());
    }

    private List<ItemStack> stacks(Map<I, Long> goods) {
        List<ItemStack> stacks = new ArrayList<>();
        goods.forEach((key, amount) -> {
            long left = amount;
            while (left > 0) {
                int count = (int) Math.min(left, stack(key, 1).getMaxStackSize());
                stacks.add(stack(key, count));
                left -= count;
            }
        });
        return List.copyOf(stacks);
    }

    private static TransferResult refused(TransferResult.Why why) {
        return new TransferResult.Refused(why);
    }
}
