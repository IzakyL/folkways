package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ForgeSites;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.vanilla.farming.FarmingTrade;
import io.github.izakyl.folkways.vanilla.supply.SupplyBox;
import io.github.izakyl.folkways.vanilla.supply.SupplyContent;
import io.github.izakyl.folkways.vanilla.wares.CraftingTrade;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;

// The main hand persists the actual cargo. A new plan after a reload, a changed order or a
// competing delivery can use it immediately, without taking another stack from storage.
final class Hauling {
    private final Map<BlockPos, Long> blocked = new HashMap<>();
    @Nullable
    private BlockPos walkingTo;
    private long deadline;
    private long nextInspection;

    void tick(ServerLevel level, ForgeSites sites, ResidentEntity resident) {
        long now = level.getGameTime();
        blocked.values().removeIf(until -> now >= until);
        ItemStack cargo = resident.getMainHandItem();
        boolean haul = resident.licences().of(Vocations.required(Vocations.HAULING)).isPresent();
        List<ItemStack> orders = new ArrayList<>();
        for (BlockPos destination : sites.chests()) {
            ItemStack target = sites.target(destination);
            if (target.isEmpty() || (!cargo.isEmpty() && !ItemStack.isSameItemSameTags(target, cargo))) {
                continue;
            }
            Container store = store(level, sites, destination);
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
            orders.add(target.copyWithCount(missing));
            if (!haul) {
                continue;
            }
            for (BlockPos source : sites.chests()) {
                if (source.equals(destination)) {
                    continue;
                }
                Container supplies = store(level, sites, source);
                if (supplies == null) {
                    continue;
                }
                ItemStack reserved = sites.target(source);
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

        if (cargo.isEmpty() && work(level, sites.colony(), resident, orders, haul)) {
            return;
        }

        // Surplus returns to untargeted storage. Never discard it when a chest is missing or full.
        if (!cargo.isEmpty()) {
            for (BlockPos pos : sites.chests()) {
                if (sites.target(pos).isEmpty()) {
                    Container store = store(level, sites, pos);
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

    private boolean work(ServerLevel level, Colony colony, ResidentEntity resident, List<ItemStack> orders, boolean haul) {
        if (level.getGameTime() < nextInspection) {
            return false;
        }
        boolean craft = !orders.isEmpty()
            && resident.licences().of(Vocations.required(CraftingTrade.CRAFTING)).isPresent();
        boolean farm = resident.licences().of(Vocations.required(FarmingTrade.VOCATION)).isPresent();
        for (BlockPos site : Workshops.sites(colony)) {
            if (blocked.containsKey(site) || !level.hasChunkAt(site)) {
                continue;
            }
            if (haul && level.getBlockEntity(site) instanceof SupplyBox box && Workshops.owns(colony, box)) {
                for (ItemStack order : orders) {
                    if (box.allows(order.getItem()) && ItemStack.isSameItemSameTags(order, new ItemStack(order.getItem()))) {
                        if (at(resident, site)) {
                            resident.setItemInHand(InteractionHand.MAIN_HAND, SupplyContent.withdraw(box, order));
                        }
                        return true;
                    }
                }
                continue;
            }
            var state = level.getBlockState(site);
            boolean field = state.is(Blocks.FARMLAND) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT);
            if (field ? !farm : !craft) {
                continue;
            }
            var supplies = new Supplies(level, colony, site);
            Runnable work = null;
            if (!field) {
                for (ItemStack order : orders) {
                    if (state.is(Blocks.CRAFTING_TABLE)) {
                        work = Assembly.craft(level, site, resident, supplies, order);
                    } else if (state.is(Blocks.SMITHING_TABLE)) {
                        work = Assembly.smith(level, site, resident, supplies, order);
                    } else if (state.is(Blocks.STONECUTTER)) {
                        work = Assembly.cut(level, resident, supplies, order);
                    } else if (level.getBlockEntity(site) instanceof AbstractFurnaceBlockEntity furnace
                            && Workshops.owns(colony, furnace)) {
                        work = Cooking.work(level, resident, supplies, order, furnace);
                    }
                    if (work != null) {
                        break;
                    }
                }
            } else {
                work = Farming.work(level, site, resident, supplies);
            }
            if (work != null) {
                if (at(resident, site)) {
                    work.run();
                    resident.swing(InteractionHand.MAIN_HAND);
                    var trade = field ? FarmingTrade.VOCATION : CraftingTrade.CRAFTING;
                    Bodies.credit(resident, Vocations.required(trade), 1, level.random);
                }
                return true;
            }
        }
        nextInspection = level.getGameTime() + 20;
        return false;
    }

    @Nullable
    private Container store(ServerLevel level, ForgeSites sites, BlockPos pos) {
        // Register each half of a double chest separately, respecting its ownership marker.
        if (!blocked.containsKey(pos) && sites.hasStorage(level, pos)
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
        // A resident may still be landing from the previous stop. Navigation cannot start mid-air.
        if (!resident.onGround() && !resident.isInWater()) {
            return false;
        }
        // The single-position overload redirects solid blocks to their top. Aim for a free face instead.
        var path = navigation.createPath(Set.of(pos), 1);
        if (path == null || !path.canReach() || !navigation.moveTo(path, 1.0)) {
            blocked.put(pos, now + 200);
            walkingTo = null;
        }
        return false;
    }

    static int count(Container store, ItemStack target) {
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
