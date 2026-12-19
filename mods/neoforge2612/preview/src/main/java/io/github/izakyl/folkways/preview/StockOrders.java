package io.github.izakyl.folkways.preview;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedDataType;

final class StockOrders extends BookLedger {
    private record Store(BlockPos pos, ItemStack target) {
        static final Codec<Store> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockPos.CODEC.fieldOf("pos").forGetter(Store::pos),
            ItemStack.OPTIONAL_CODEC.fieldOf("target").forGetter(Store::target)
        ).apply(instance, Store::new));
    }

    private static final SavedDataType<StockOrders> TYPE = new SavedDataType<>(
        PlatformIds.of("folkways_preview", "stores"), StockOrders::new,
        RecordCodecBuilder.create(instance -> instance.group(
            BlockPos.CODEC.optionalFieldOf("center").forGetter(data -> Optional.ofNullable(data.home)),
            Store.CODEC.listOf().fieldOf("stores").forGetter(StockOrders::stores),
            UUIDUtil.CODEC.optionalFieldOf("founder").forGetter(data -> Optional.ofNullable(data.founder)),
            BlockPos.CODEC.listOf().optionalFieldOf("beds", List.of())
                .forGetter(data -> List.copyOf(data.recruitedBeds)),
            BlockPos.CODEC.listOf().optionalFieldOf("workshops", List.of())
                .forGetter(data -> List.copyOf(data.tables))
        ).apply(instance, StockOrders::new)));

    static StockOrders get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    private StockOrders() {
    }

    private StockOrders(Optional<BlockPos> center, List<Store> stores, Optional<UUID> owner, List<BlockPos> beds,
            List<BlockPos> workshops) {
        home = center.orElse(null);
        founder = owner.orElse(null);
        recruitedBeds.addAll(beds);
        tables.addAll(workshops);
        stores.forEach(store -> orders.put(store.pos(), store.target()));
    }

    private List<Store> stores() {
        return orders.entrySet().stream().map(entry -> new Store(entry.getKey(), entry.getValue())).toList();
    }
}
