package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.Containers;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

// The main hand persists the actual cargo. A new plan after a reload, a changed order or a
// competing delivery can use it immediately, without taking another stack from storage.
final class Hauling {
    private final Map<BlockPos, Long> blocked = new HashMap<>();
    @Nullable
    private BlockPos walkingTo;
    private long deadline;

    void tick(ServerLevel level, Colony colony, ResidentEntity resident) {
        long now = level.getGameTime();
        blocked.values().removeIf(until -> now >= until);
        ItemStack cargo = resident.getMainHandItem();
        for (BlockPos destination : colony.chests()) {
            ItemStack target = colony.target(destination);
            if (target.isEmpty() || (!cargo.isEmpty() && !ItemStack.isSameItemSameTags(target, cargo))) {
                continue;
            }
            Container store = store(level, colony, destination);
            if (store == null) {
                continue;
            }
            int missing = target.getCount() - count(store, target);
            if (missing <= 0 || !hasSpace(store, target)) {
                continue;
            }
            if (!cargo.isEmpty()) {
                deliver(resident, destination, store, missing);
                return;
            }
            for (BlockPos source : colony.chests()) {
                if (source.equals(destination)) {
                    continue;
                }
                Container supplies = store(level, colony, source);
                if (supplies == null) {
                    continue;
                }
                ItemStack reserved = colony.target(source);
                int keep = ItemStack.isSameItemSameTags(reserved, target) ? reserved.getCount() : 0;
                int available = count(supplies, target) - keep;
                if (available > 0) {
                    if (at(resident, source)) {
                        int amount = Math.min(Math.min(available, missing), target.getMaxStackSize());
                        ItemStack taken = Containers.extract(supplies,
                            stack -> ItemStack.isSameItemSameTags(stack, target), amount);
                        resident.setItemInHand(InteractionHand.MAIN_HAND, taken);
                    }
                    return;
                }
            }
        }

        // Surplus returns to untargeted storage. Never discard it when a chest is missing or full.
        if (!cargo.isEmpty()) {
            for (BlockPos pos : colony.chests()) {
                if (colony.target(pos).isEmpty()) {
                    Container store = store(level, colony, pos);
                    if (store != null && hasSpace(store, cargo)) {
                        deliver(resident, pos, store, cargo.getCount());
                        return;
                    }
                }
            }
        }
        resident.getNavigation().stop();
        walkingTo = null;
    }

    @Nullable
    private Container store(ServerLevel level, Colony colony, BlockPos pos) {
        // Register each half of a double chest separately, respecting its ownership marker.
        if (!blocked.containsKey(pos) && colony.hasStorage(level, pos)
                && level.getBlockEntity(pos) instanceof Container container && Containers.known(container)) {
            return container;
        }
        return null;
    }

    private void deliver(ResidentEntity resident, BlockPos pos, Container store, int amount) {
        if (at(resident, pos)) {
            ItemStack cargo = resident.getMainHandItem();
            ItemStack offered = cargo.copyWithCount(Math.min(cargo.getCount(), amount));
            ItemStack left = Containers.insert(store, offered);
            cargo.shrink(offered.getCount() - left.getCount());
        }
    }

    private boolean at(ResidentEntity resident, BlockPos pos) {
        var navigation = resident.getNavigation();
        if (pos.closerToCenterThan(resident.position(), 2.0)) {
            navigation.stop();
            walkingTo = null;
            return true;
        }
        long now = resident.level().getGameTime();
        if (!pos.equals(walkingTo)) {
            walkingTo = pos;
            deadline = now + 400;
        } else if (now >= deadline) {
            blocked.put(pos, now + 200);
            navigation.stop();
            walkingTo = null;
            return false;
        } else if (!navigation.isDone()) {
            return false;
        }
        var path = navigation.createPath(pos, 1);
        if (path == null || !path.canReach() || !navigation.moveTo(path, 1.0)) {
            blocked.put(pos, now + 200);
            walkingTo = null;
        }
        return false;
    }

    private static int count(Container store, ItemStack target) {
        int count = 0;
        for (int slot = 0; slot < store.getContainerSize(); slot++) {
            ItemStack stack = store.getItem(slot);
            if (ItemStack.isSameItemSameTags(stack, target)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static boolean hasSpace(Container store, ItemStack target) {
        int capacity = Math.min(store.getMaxStackSize(), target.getMaxStackSize());
        for (int slot = 0; slot < store.getContainerSize(); slot++) {
            ItemStack stack = store.getItem(slot);
            if (stack.isEmpty() || (stack.getCount() < capacity && ItemStack.isSameItemSameTags(stack, target))) {
                return true;
            }
        }
        return false;
    }
}
