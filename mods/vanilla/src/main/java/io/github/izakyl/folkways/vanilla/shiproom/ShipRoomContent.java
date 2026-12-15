package io.github.izakyl.folkways.vanilla.shiproom;

import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ShipRoomContent {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("folkways_vanilla");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("folkways_vanilla");
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "folkways_vanilla");

    public static final DeferredBlock<Block> SPOTTING_SCOPE = BLOCKS.register("spotting_scope",
        () -> new HorizontalStation(BlockBehaviour.Properties.of().strength(3).noOcclusion()));
    public static final DeferredBlock<WinchDrumBlock> WINCH_DRUM = BLOCKS.register("winch_drum", WinchDrumBlock::new);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WinchBlockEntity>> WINCH_ENTITY =
        BLOCK_ENTITIES.register("winch_drum", () -> BlockEntityType.Builder.of(
            WinchBlockEntity::new, WINCH_DRUM.get()).build(null));

    public static final DeferredBlock<GunDirectorBlock> GUN_DIRECTOR =
        BLOCKS.register("gun_director", GunDirectorBlock::new);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GunDirectorBlockEntity>> GUN_DIRECTOR_ENTITY =
        BLOCK_ENTITIES.register("gun_director", () -> BlockEntityType.Builder.of(
            GunDirectorBlockEntity::new, GUN_DIRECTOR.get()).build(null));

    public static final DeferredBlock<BombRackBlock> BOMB_RACK = BLOCKS.register("bomb_rack", BombRackBlock::new);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BombRackBlockEntity>> BOMB_RACK_ENTITY =
        BLOCK_ENTITIES.register("bomb_rack", () -> BlockEntityType.Builder.of(
            BombRackBlockEntity::new, BOMB_RACK.get()).build(null));

    private ShipRoomContent() {
    }

    public static void install(IEventBus bus) {
        if (!OptionalIntegrations.CREATE.enabled()) return;
        for (var block : BLOCKS.getEntries()) {
            ITEMS.register(block.getId().getPath(), () -> new BlockItem(block.get(), new Item.Properties()));
        }
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        RoomReadings.install();
        WinchControl.install();
        if (OptionalIntegrations.CBC.enabled()) {
            GunDeckControl.install();
        }
        BombBayControl.install(bus);
        bus.addListener(BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey().equals(CreativeModeTabs.REDSTONE_BLOCKS)) {
                ITEMS.getEntries().forEach(item -> event.accept(item.get()));
            }
        });
    }
}
