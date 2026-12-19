package io.github.izakyl.folkways.preview;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

final class StockOrders extends SavedData implements StorageCommands.StoreTargets {
    private record Store(BlockPos pos, ItemStack target) {
        static final Codec<Store> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockPos.CODEC.fieldOf("pos").forGetter(Store::pos),
            ItemStack.OPTIONAL_CODEC.fieldOf("target").forGetter(Store::target)
        ).apply(instance, Store::new));
    }

    static final SavedDataType<StockOrders> TYPE = new SavedDataType<>(
        PlatformIds.of("folkways_preview", "stores"), () -> new StockOrders(Optional.empty(), List.of()),
        RecordCodecBuilder.create(instance -> instance.group(
            BlockPos.CODEC.optionalFieldOf("center").forGetter(orders -> Optional.ofNullable(orders.center)),
            Store.CODEC.listOf().fieldOf("stores").forGetter(StockOrders::stores)
        ).apply(instance, StockOrders::new)));

    private final Map<BlockPos, ItemStack> targets = new LinkedHashMap<>();

    private BlockPos center;

    static StockOrders get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    private StockOrders(Optional<BlockPos> center, List<Store> stores) {
        this.center = center.orElse(null);
        stores.forEach(store -> targets.put(store.pos(), store.target()));
    }

    private List<Store> stores() {
        return targets.entrySet().stream().map(entry -> new Store(entry.getKey(), entry.getValue())).toList();
    }

    @Override
    public boolean found(BlockPos pos) {
        if (center != null) return false;
        center = pos.immutable();
        setDirty();
        return true;
    }

    @Override
    public BlockPos center() {
        return center;
    }

    @Override
    public Map<BlockPos, ItemStack> targets() {
        return java.util.Collections.unmodifiableMap(targets);
    }

    @Override
    public boolean register(BlockPos pos) {
        if (targets.putIfAbsent(pos.immutable(), ItemStack.EMPTY) != null) return false;
        setDirty();
        return true;
    }

    @Override
    public boolean unregister(BlockPos pos) {
        if (targets.remove(pos) == null) return false;
        setDirty();
        return true;
    }

    @Override
    public boolean stock(BlockPos pos, ItemStack target) {
        if (targets.replace(pos, target.copy()) == null) return false;
        setDirty();
        return true;
    }

}
