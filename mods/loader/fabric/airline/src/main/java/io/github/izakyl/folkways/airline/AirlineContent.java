package io.github.izakyl.folkways.airline;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class AirlineContent {
    private static final ResourceLocation ID = PlatformIds.of(FolkwaysAirlineMod.ID, "airport_tower");
    private static final AirportTowerBlock TOWER = new AirportTowerBlock(BlockBehaviour.Properties.of()
        .strength(5.0F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.METAL));
    private static final BlockEntityType<AirportTower> TOWER_TYPE = BlockEntityType.Builder.of(AirportTower::new, TOWER).build(null);

    public static final Supplier<AirportTowerBlock> AIRPORT_TOWER = () -> TOWER;
    public static final Supplier<BlockEntityType<AirportTower>> AIRPORT_TOWER_ENTITY = () -> TOWER_TYPE;

    private AirlineContent() {
    }

    public static void register() {
        Registry.register(BuiltInRegistries.BLOCK, ID, TOWER);
        Registry.register(BuiltInRegistries.ITEM, ID, new BlockItem(TOWER, new Item.Properties()));
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ID, TOWER_TYPE);
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS)
            .register(entries -> entries.accept(TOWER));
    }
}
