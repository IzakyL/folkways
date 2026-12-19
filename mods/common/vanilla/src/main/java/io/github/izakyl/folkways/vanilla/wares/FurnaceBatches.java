package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.base.persist.Required;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Training follows the input in insertion order. Only the oldest remaining batch advances cooking. */
public final class FurnaceBatches {
    private final Deque<CompoundTag> batches = new ArrayDeque<>();
    private double fraction;
    private ItemStack input = ItemStack.EMPTY;

    private int knownCount() {
        return batches.stream().mapToInt(tag -> Required.integer(tag, "count")).sum();
    }

    public void sync(int count) {
        int known = knownCount();
        int removed = Math.max(0, known - count);
        while (removed > 0 && !batches.isEmpty()) {
            CompoundTag first = batches.getFirst();
            int remaining = Required.integer(first, "count");
            int used = Math.min(removed, remaining);
            removed -= used;
            if (used == remaining) {
                batches.removeFirst();
                fraction = 0;
            } else {
                first.putInt("count", remaining - used);
            }
        }
        if (count > known) append(count - known, 0);
    }

    private void append(int count, double speed) {
        if (count <= 0) return;
        CompoundTag part = new CompoundTag();
        part.putInt("count", count);
        part.putDouble("speed", speed);
        batches.addLast(part);
    }

    public long cookingTicks(int progress, int total) {
        if (total <= progress || batches.isEmpty()) return 0;
        // The first tick of a batch never gets training. Each later tick can advance the fractional bonus.
        int start = progress == 0 ? 1 : 0;
        double speed = Required.doubleValue(batches.getFirst(), "speed");
        return start + (long) Math.ceil(Math.max(0, total - progress - start - fraction) / (1 + speed));
    }

    private void reset(ItemStack next) {
        batches.clear();
        fraction = 0;
        input = next.copy();
    }

    public void replace(ItemStack old, ItemStack next) {
        if (!StackIdentity.same(old, next)) {
            reset(next);
        } else if (next.getCount() < knownCount()) {
            sync(next.getCount());
        }
    }

    public void loaded(ItemStack current, int previousCount, int inserted, double speed) {
        sync(previousCount);
        append(inserted, Mth.clamp(speed, 0, .5));
        input = current.copy();
    }

    public int advance(ItemStack current, BlockState state, int progress, int total) {
        if (!StackIdentity.same(current, input)) reset(current);
        sync(current.getCount());
        if (progress <= 0 || total <= 1 || batches.isEmpty() || !state.getValue(BlockStateProperties.LIT)) {
            return progress;
        }
        fraction += Required.doubleValue(batches.getFirst(), "speed");
        int extra = (int) fraction;
        fraction -= extra;
        return Math.min(total - 1, progress + extra);
    }

    public void save(CompoundTag tag) {
        ListTag list = new ListTag();
        batches.forEach(part -> list.add(part.copy()));
        tag.put("FolkwaysFurnaceBatches", list);
        tag.putDouble("FolkwaysFurnaceFraction", fraction);
    }

    public void load(CompoundTag tag, ItemStack current) {
        batches.clear();
        // Commands, item block_entity_data and templates can supply either top-level field independently.
        for (Tag entry : tag.getList("FolkwaysFurnaceBatches", Tag.TAG_COMPOUND)) {
            CompoundTag part = (CompoundTag) entry;
            Required.doubleValue(part, "speed");
            if (Required.integer(part, "count") > 0) batches.addLast(part.copy());
        }
        fraction = tag.getDouble("FolkwaysFurnaceFraction");
        input = current.copy();
    }
}
