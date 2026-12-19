package io.github.izakyl.folkways.preview;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.StackIdentity;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

final class StockOrders extends SavedData {
    private record Store(BlockPos pos, ItemStack target) {
        static final Codec<Store> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockPos.CODEC.fieldOf("pos").forGetter(Store::pos),
            ItemStack.OPTIONAL_CODEC.fieldOf("target").forGetter(Store::target)
        ).apply(instance, Store::new));
    }

    static final SavedDataType<StockOrders> TYPE = new SavedDataType<>(
        PlatformIds.of("folkways_preview", "stores"), () -> new StockOrders(List.of()),
        Store.CODEC.listOf().xmap(StockOrders::new, StockOrders::stores));

    private final Map<BlockPos, ItemStack> targets = new LinkedHashMap<>();

    private StockOrders(List<Store> stores) {
        stores.forEach(store -> targets.put(store.pos(), store.target()));
    }

    private List<Store> stores() {
        return targets.entrySet().stream().map(entry -> new Store(entry.getKey(), entry.getValue())).toList();
    }

    boolean register(BlockPos pos) {
        if (targets.putIfAbsent(pos.immutable(), ItemStack.EMPTY) != null) return false;
        setDirty();
        return true;
    }

    boolean unregister(BlockPos pos) {
        if (targets.remove(pos) == null) return false;
        setDirty();
        return true;
    }

    boolean stock(BlockPos pos, ItemStack target) {
        if (targets.replace(pos, target.copy()) == null) return false;
        setDirty();
        return true;
    }

    ItemStack target(BlockPos pos) {
        return targets.get(pos);
    }

    static int count(Container container, ItemStack target) {
        int count = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (StackIdentity.same(stack, target)) count += stack.getCount();
        }
        return count;
    }
}
