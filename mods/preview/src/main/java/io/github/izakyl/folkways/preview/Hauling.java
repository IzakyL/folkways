package io.github.izakyl.folkways.preview;

import io.github.izakyl.folkways.core.base.StackIdentity;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/** Each resident replans from its persisted hand stack. No pending transfer owns a second copy. */
public final class Hauling {
    private final Map<BlockPos, Long> unreachable = new HashMap<>();
    private BlockPos destination;
    private long deadline;

    public void tick(ServerLevel level, StorageCommands.StoreTargets colony, PathfinderMob resident) {
        long now = level.getGameTime();
        unreachable.values().removeIf(until -> until <= now);
        boolean missingStock = false;
        ItemStack held = resident.getMainHandItem();
        for (var order : colony.targets().entrySet()) {
            ItemStack wanted = order.getValue();
            if (wanted.isEmpty() || (!held.isEmpty() && !StackIdentity.same(held, wanted))) {
                continue;
            }
            Container store = store(level, order.getKey());
            if (store == null) {
                continue;
            }
            int need = Math.min(wanted.getCount() - count(store, wanted), capacity(store, wanted));
            if (need <= 0) {
                continue;
            }
            if (!held.isEmpty()) {
                if (arrived(resident, order.getKey(), now)) {
                    // Deliver the whole batch, including any surplus from an indivisible recipe.
                    put(store, held, held.getCount());
                }
                return;
            }
            for (var supply : colony.targets().entrySet()) {
                if (order.getKey().equals(supply.getKey())) {
                    continue;
                }
                Container source = store(level, supply.getKey());
                if (source == null) {
                    continue;
                }
                ItemStack reserved = supply.getValue();
                int keep = StackIdentity.same(reserved, wanted) ? reserved.getCount() : 0;
                int available = count(source, wanted) - keep;
                if (available <= 0) {
                    continue;
                }
                if (arrived(resident, supply.getKey(), now)) {
                    for (int i = 0; i < source.getContainerSize(); i++) {
                        if (StackIdentity.same(source.getItem(i), wanted)) {
                            resident.setItemInHand(InteractionHand.MAIN_HAND, source.removeItem(i, Math.min(need, available)));
                            source.setChanged();
                            break;
                        }
                    }
                }
                return;
            }
            missingStock = true;
        }

        if (missingStock && held.isEmpty() && work(level, colony, resident, now)) {
            return;
        }

        // A canceled or concurrently filled order must not strand cargo on the worker.
        if (!held.isEmpty()) {
            for (var entry : colony.targets().entrySet()) {
                if (!entry.getValue().isEmpty()) {
                    continue;
                }
                Container fallback = store(level, entry.getKey());
                if (fallback != null && capacity(fallback, held) > 0) {
                    if (arrived(resident, entry.getKey(), now)) {
                        put(fallback, held, held.getCount());
                    }
                    return;
                }
            }
        }
        if (destination != null) {
            resident.getNavigation().stop();
            destination = null;
        }
    }

    private boolean work(ServerLevel level, StorageCommands.StoreTargets colony, PathfinderMob resident, long now) {
        for (var table : colony.workshops()) {
            if (unreachable.containsKey(table) || !level.hasChunkAt(table)
                    || !level.getBlockState(table).is(Blocks.CRAFTING_TABLE)) {
                continue;
            }
            if (!arrived(resident, table, now)) {
                return true;
            }
            for (var order : colony.targets().entrySet()) {
                var target = order.getValue();
                var store = store(level, order.getKey());
                if (target.isEmpty() || store == null || count(store, target) >= target.getCount()) {
                    continue;
                }
                int room = capacity(store, target);
                if (room > 0) {
                    var output = Workshop.craft(level, colony, table, target, room);
                    if (!output.isEmpty()) {
                        resident.setItemInHand(InteractionHand.MAIN_HAND, output);
                        return true;
                    }
                }
            }
            // Retry after one second so other tables can make progress while this one lacks inputs.
            unreachable.put(table, now + 20);
        }
        return false;
    }

    private Container store(ServerLevel level, BlockPos pos) {
        if (unreachable.containsKey(pos) || !level.hasChunkAt(pos)) {
            return null;
        }
        var block = level.getBlockEntity(pos);
        return block instanceof ChestBlockEntity || block instanceof BarrelBlockEntity ? (Container) block : null;
    }

    private boolean arrived(PathfinderMob resident, BlockPos pos, long now) {
        var navigation = resident.getNavigation();
        if (pos.closerToCenterThan(resident.position(), 2.0)) {
            navigation.stop();
            destination = null;
            return true;
        }
        if (!pos.equals(destination)) {
            destination = pos;
            deadline = now + 400;
        } else if (now < deadline && !navigation.isDone()) {
            return false;
        }
        var path = navigation.createPath(pos, 1);
        if (now >= deadline || path == null || !path.canReach() || !navigation.moveTo(path, 1.0)) {
            unreachable.put(pos, now + 200);
            navigation.stop();
            destination = null;
        }
        return false;
    }

    private static int count(Container store, ItemStack wanted) {
        int total = 0;
        for (int i = 0; i < store.getContainerSize(); i++) {
            ItemStack stack = store.getItem(i);
            if (StackIdentity.same(stack, wanted)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static int capacity(Container store, ItemStack wanted) {
        int total = 0;
        for (int i = 0; i < store.getContainerSize(); i++) {
            total += room(store, i, wanted);
        }
        return total;
    }

    private static int room(Container store, int slot, ItemStack wanted) {
        ItemStack stack = store.getItem(slot);
        if (!store.canPlaceItem(slot, wanted) || (!stack.isEmpty() && !StackIdentity.same(stack, wanted))) {
            return 0;
        }
        return Math.max(0, Math.min(store.getMaxStackSize(), wanted.getMaxStackSize()) - stack.getCount());
    }

    private static void put(Container store, ItemStack held, int amount) {
        for (int i = 0; i < store.getContainerSize() && amount > 0; i++) {
            int move = Math.min(amount, room(store, i, held));
            if (move > 0) {
                store.setItem(i, held.copyWithCount(store.getItem(i).getCount() + move));
                held.shrink(move);
                amount -= move;
                store.setChanged();
            }
        }
    }
}
