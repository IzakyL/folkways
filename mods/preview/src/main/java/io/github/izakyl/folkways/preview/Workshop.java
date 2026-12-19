package io.github.izakyl.folkways.preview;

import io.github.izakyl.folkways.core.base.StackIdentity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/** Craft one batch from registered inventories touching the table, entirely on the server thread. */
final class Workshop {
    private Workshop() {
    }

    private record Unit(Container store, int slot, ItemStack sample) {
    }

    static ItemStack craft(ServerLevel level, StorageCommands.StoreTargets colony, BlockPos table,
            ItemStack target, int room) {
        var units = new ArrayList<Unit>();
        for (Direction side : Direction.values()) {
            var pos = table.relative(side);
            var reserve = colony.target(pos);
            if (reserve == null || !level.hasChunkAt(pos)) {
                continue;
            }
            var entity = level.getBlockEntity(pos);
            if (entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity) {
                collect(units, (Container) entity, reserve);
            }
        }
        if (units.isEmpty()) {
            return ItemStack.EMPTY;
        }
        for (var recipe : Crafting.recipes(level, target)) {
            if (recipe.isEmpty() || recipe.size() > 9 || units.size() < recipe.size()) {
                continue;
            }
            var selected = match(recipe, units);
            if (selected.isEmpty()) {
                continue;
            }
            var inputs = selected.stream().map(unit -> unit.sample().copy()).toList();
            var result = Crafting.assemble(level, inputs, target);
            if (result.isEmpty() || result.getCount() > room || !StackIdentity.same(result, target)) {
                continue;
            }
            for (var unit : selected) {
                unit.store.removeItem(unit.slot, 1);
                unit.store.setChanged();
            }
            return result;
        }
        return ItemStack.EMPTY;
    }

    private static void collect(List<Unit> units, Container store, ItemStack reserve) {
        int remaining = reserve.getCount();
        for (int slot = 0; slot < store.getContainerSize(); slot++) {
            var stack = store.getItem(slot);
            int available = stack.getCount();
            if (remaining > 0 && StackIdentity.same(stack, reserve)) {
                int kept = Math.min(remaining, available);
                remaining -= kept;
                available -= kept;
            }
            if (available > 0) {
                var unit = new Unit(store, slot, stack.copyWithCount(1));
                // No crafting grid can consume more than nine items from a single slot.
                for (int i = 0; i < Math.min(9, available); i++) {
                    units.add(unit);
                }
            }
        }
    }

    private static List<Unit> match(List<Predicate<ItemStack>> recipe, List<Unit> units) {
        int[] assigned = new int[units.size()];
        Arrays.fill(assigned, -1);
        for (int ingredient = 0; ingredient < recipe.size(); ingredient++) {
            if (!assign(ingredient, recipe, units, assigned, new boolean[units.size()])) {
                return List.of();
            }
        }
        Unit[] selected = new Unit[recipe.size()];
        for (int i = 0; i < assigned.length; i++) {
            if (assigned[i] >= 0) {
                selected[assigned[i]] = units.get(i);
            }
        }
        return List.of(selected);
    }

    // Move a flexible ingredient to a different unit when a later ingredient needs this one.
    private static boolean assign(int ingredient, List<Predicate<ItemStack>> recipe, List<Unit> units,
            int[] assigned, boolean[] seen) {
        for (int i = 0; i < units.size(); i++) {
            if (seen[i] || !recipe.get(ingredient).test(units.get(i).sample)) {
                continue;
            }
            seen[i] = true;
            if (assigned[i] < 0 || assign(assigned[i], recipe, units, assigned, seen)) {
                assigned[i] = ingredient;
                return true;
            }
        }
        return false;
    }
}
