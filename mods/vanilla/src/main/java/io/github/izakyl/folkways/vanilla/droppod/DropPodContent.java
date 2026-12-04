package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.combat.api.Vehicles;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class DropPodContent {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("folkways_vanilla");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("folkways_vanilla");
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "folkways_vanilla");
    private static final DeferredRegister<EntityType<?>> ENTITIES =
        DeferredRegister.create(Registries.ENTITY_TYPE, "folkways_vanilla");

    public static final net.neoforged.neoforge.registries.DeferredBlock<DropPodLauncher> LAUNCHER =
        BLOCKS.register("drop_pod_launcher", () -> new DropPodLauncher(BlockBehaviour.Properties.of()
            .strength(4).noOcclusion().noCollission()));
    public static final net.neoforged.neoforge.registries.DeferredItem<Item> LAUNCHER_ITEM =
        ITEMS.register("drop_pod_launcher", () -> new BlockItem(LAUNCHER.get(), new Item.Properties()));
    public static final net.neoforged.neoforge.registries.DeferredItem<Item> POD =
        ITEMS.register("drop_pod", () -> new Item(new Item.Properties().stacksTo(1)));
    public static final net.neoforged.neoforge.registries.DeferredHolder<BlockEntityType<?>, BlockEntityType<LauncherBlockEntity>> LAUNCHER_ENTITY =
        BLOCK_ENTITIES.register("drop_pod_launcher", () -> BlockEntityType.Builder.of(
            LauncherBlockEntity::new, LAUNCHER.get()).build(null));
    public static final net.neoforged.neoforge.registries.DeferredHolder<EntityType<?>, EntityType<DropPodEntity>> POD_ENTITY =
        ENTITIES.register("drop_pod", () -> EntityType.Builder.<DropPodEntity>of(DropPodEntity::new, MobCategory.MISC)
            .sized(.85f, 1.9f).clientTrackingRange(12).updateInterval(1).build("folkways_vanilla:drop_pod"));

    private DropPodContent() {
    }

    public static void install(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ENTITIES.register(bus);
        bus.addListener(RegisterCapabilitiesEvent.class, event -> event.registerBlockEntity(
            Capabilities.ItemHandler.BLOCK, LAUNCHER_ENTITY.get(), (box, side) -> box.ammunition()));
        Vehicles.register(new LauncherVehicles());
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) DropPodClient.install(bus);
    }
}
