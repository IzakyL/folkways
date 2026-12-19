package io.github.izakyl.folkways.airline;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.registries.RegistryObject;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.DeferredRegister;

public final class AirlineContent {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, FolkwaysAirlineMod.ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, FolkwaysAirlineMod.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(
        Registries.BLOCK_ENTITY_TYPE, FolkwaysAirlineMod.ID);
    public static final RegistryObject<AirportTowerBlock> AIRPORT_TOWER = BLOCKS.register("airport_tower",
        () -> new AirportTowerBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK)));
    public static final RegistryObject<BlockEntityType<AirportTower>> AIRPORT_TOWER_ENTITY =
        ENTITIES.register("airport_tower", () -> BlockEntityType.Builder.of(AirportTower::new,
            AIRPORT_TOWER.get()).build(null));

    private AirlineContent() {
    }

    public static void register(IEventBus bus) {
        ITEMS.register("airport_tower", () -> new BlockItem(AIRPORT_TOWER.get(), new Item.Properties()));
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey().equals(CreativeModeTabs.FUNCTIONAL_BLOCKS)) {
                event.accept(AIRPORT_TOWER.get());
            }
        });
    }
}
