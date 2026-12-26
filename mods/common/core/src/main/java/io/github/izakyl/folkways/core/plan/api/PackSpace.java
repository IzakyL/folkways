package io.github.izakyl.folkways.core.plan.api;

import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.resident.api.Pack;

import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.Amount;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/**
 * A planning view of the pack. Goods the resident keeps never leave their cells, which take more of the same goods but
 * nothing else, and are not counted among the cells cargo may use.
 */
public final class PackSpace {
    // `stack` is all that lies in the cell, `kept` how much of it stays there.
    private record Cell(ItemStack stack, int kept, ToIntFunction<ItemStack> limit) {
    }

    private final List<Cell> cells;
    private final int size;
    private final int occupied;

    private PackSpace(List<Cell> cells) {
        this.cells = List.copyOf(cells);
        size = (int) cells.stream().filter(cell -> cell.kept() == 0).count();
        occupied = (int) cells.stream().filter(cell -> cell.kept() == 0 && !cell.stack().isEmpty()).count();
    }

    public static PackSpace of(Pack pack, List<ItemStack> cargo) {
        List<ItemStack> remaining = cargo.stream().map(ItemStack::copy).toList();
        // What is kept is counted off the first stacks, so the cargo is looked for from the last.
        int[] loose = new int[pack.getContainerSize()];
        for (int slot = loose.length - 1; slot >= 0; slot--) {
            ItemStack actual = pack.getItem(slot);
            int count = 0;
            for (ItemStack stack : remaining) {
                if (StackIdentity.same(actual, stack)) {
                    int used = Math.min(actual.getCount() - count, stack.getCount());
                    count += used;
                    stack.shrink(used);
                }
            }
            loose[slot] = count;
        }
        List<Cell> cells = new ArrayList<>();
        for (int slot = 0; slot < loose.length; slot++) {
            ItemStack actual = pack.getItem(slot);
            int kept = actual.getCount() - loose[slot];
            if (slot < pack.ownCells()) {
                int limit = pack.slotLimit(slot, new ItemStack(net.minecraft.world.item.Items.STONE));
                cells.add(new Cell(actual.copy(), kept, stack -> Math.min(limit, stack.getMaxStackSize())));
                continue;
            }
            // Evaluate native admission on the server thread. Unknown component variants are refused
            // conservatively rather than consulting a worn inventory from the background solver.
            Map<ItemSpec, Integer> limits = new LinkedHashMap<>();
            for (var item : BuiltInRegistries.ITEM) {
                ItemStack sample = item.getDefaultInstance();
                if (!sample.isEmpty()) {
                    limits.put(ItemSpec.exact(sample), pack.slotLimit(slot, sample));
                }
            }
            for (ItemStack stack : cargo) {
                if (!stack.isEmpty()) {
                    limits.put(ItemSpec.exact(stack), pack.slotLimit(slot, stack));
                }
            }
            Map<ItemSpec, Integer> captured = Map.copyOf(limits);
            cells.add(new Cell(actual.copy(), kept, stack -> stack.isEmpty() ? 0
                : captured.getOrDefault(ItemSpec.exact(stack), 0)));
        }
        return new PackSpace(cells);
    }

    public int size() {
        return size;
    }

    public int free() {
        return size - occupied;
    }

    /** What the resident keeps in each cell, which decides how much more goes in there. */
    public List<Integer> kept() {
        return cells.stream().map(Cell::kept).toList();
    }

    public long capacity(ItemSpec goods) {
        ItemStack sample = Goods.display(goods);
        return sample.isEmpty() ? 0 : cells.stream()
            .filter(cell -> cell.kept() == 0 || StackIdentity.same(cell.stack(), sample))
            .mapToLong(cell -> Math.max(0, cell.limit().applyAsInt(sample) - cell.kept())).sum();
    }

    /** Change in occupied physical cells, or a large refusal value if native limits or filters prevent the load. */
    public int delta(Map<ItemSpec, Long> changes) {
        int used = load(changes, true);
        return used == Integer.MAX_VALUE ? used : used - occupied;
    }

    public int load(Map<ItemSpec, Long> goods) {
        return load(goods, false);
    }

    private int load(Map<ItemSpec, Long> changes, boolean current) {
        List<ItemStack> stacks = cells.stream()
            .map(cell -> cell.stack().copyWithCount(current ? cell.stack().getCount() : cell.kept())).toList();
        for (var amount : changes.entrySet()) {
            if (amount.getValue() >= 0) {
                continue;
            }
            long left = -amount.getValue();
            for (int slot = 0; slot < stacks.size(); slot++) {
                ItemStack stack = stacks.get(slot);
                if (left > 0 && Goods.matches(stack, amount.getKey())) {
                    int removed = (int) Math.min(left, stack.getCount() - cells.get(slot).kept());
                    stack.shrink(removed);
                    left -= removed;
                }
            }
        }
        // Empty slots must be replaceable while retaining the snapshot's original stacks.
        List<ItemStack> placed = new ArrayList<>(stacks);
        long unseen = 0;
        for (var amount : changes.entrySet()) {
            long left = amount.getValue();
            if (left <= 0) {
                continue;
            }
            ItemStack sample = Goods.display(amount.getKey());
            if (sample.isEmpty()) {
                // A spec with no concrete item stacks to one and reserves whole empty cells.
                if (left > size - unseen) {
                    return Integer.MAX_VALUE;
                }
                unseen += left;
                continue;
            }
            for (int pass = 0; pass < 2 && left > 0; pass++) {
                for (int slot = 0; slot < cells.size() && left > 0; slot++) {
                    ItemStack there = placed.get(slot);
                    if (there.isEmpty() != (pass == 1)
                        || !there.isEmpty() && !StackIdentity.same(there, sample)) {
                        continue;
                    }
                    int limit = Math.max(0, cells.get(slot).limit().applyAsInt(sample));
                    int used = (int) Math.min(left, Math.max(0, limit - there.getCount()));
                    if (used > 0) {
                        placed.set(slot, sample.copyWithCount(there.getCount() + used));
                        left -= used;
                    }
                }
            }
            if (left > 0) {
                return Integer.MAX_VALUE;
            }
        }
        // Unknown drops reserve whole empty cells, without a concrete item to pass through native filters.
        long used = 0;
        for (int slot = 0; slot < cells.size(); slot++) {
            if (cells.get(slot).kept() == 0 && !placed.get(slot).isEmpty()) {
                used++;
            }
        }
        return unseen > size - used ? Integer.MAX_VALUE : (int) (used + unseen);
    }

    public boolean fits(List<List<Amount>> order) {
        Map<ItemSpec, Long> changes = new LinkedHashMap<>();
        for (List<Amount> step : order) {
            for (Amount amount : step) {
                changes.merge(amount.spec(), amount.count(), Long::sum);
            }
            if (delta(changes) == Integer.MAX_VALUE) {
                return false;
            }
        }
        return true;
    }
}
