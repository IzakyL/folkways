package io.github.izakyl.folkways.vanilla.droppod;

import com.mojang.serialization.Codec;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class DropPodContent {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("folkways_vanilla");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("folkways_vanilla");
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "folkways_vanilla");
    private static final DeferredRegister<EntityType<?>> ENTITIES =
        DeferredRegister.create(Registries.ENTITY_TYPE, "folkways_vanilla");
    private static final DeferredRegister<net.minecraft.world.item.crafting.RecipeSerializer<?>> RECIPES =
        DeferredRegister.create(Registries.RECIPE_SERIALIZER, "folkways_vanilla");
    public static final DeferredHolder<net.minecraft.world.item.crafting.RecipeSerializer<?>,
        net.minecraft.world.item.crafting.RecipeSerializer<PodLoadingRecipe>> LOADING =
        RECIPES.register("pod_loading", () -> new net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer<>(PodLoadingRecipe::new));
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
        DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, "folkways_vanilla");

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> PAYLOAD =
        COMPONENTS.register("pod_payload", () -> DataComponentType.<String>builder().persistent(Codec.STRING)
            .networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    public static final DeferredBlock<DropPodLauncher> LAUNCHER =
        BLOCKS.register("drop_pod_launcher", () -> new DropPodLauncher(BlockBehaviour.Properties.of()
            .strength(4).noOcclusion()));
    public static final DeferredItem<Item> LAUNCHER_ITEM =
        ITEMS.register("drop_pod_launcher", () -> new BlockItem(LAUNCHER.get(), new Item.Properties()));
    private static final Map<PodBlock.Kind, DeferredBlock<PodBlock>> POD_BLOCKS = new EnumMap<>(PodBlock.Kind.class);
    private static final Map<PodBlock.Kind, DeferredItem<Item>> PODS = new EnumMap<>(PodBlock.Kind.class);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LauncherBlockEntity>> LAUNCHER_ENTITY =
        BLOCK_ENTITIES.register("drop_pod_launcher", () -> BlockEntityType.Builder.of(
            LauncherBlockEntity::new, LAUNCHER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PodBlockEntity>> POD_BLOCK_ENTITY =
        BLOCK_ENTITIES.register("pod", () -> BlockEntityType.Builder.of(PodBlockEntity::new,
            POD_BLOCKS.values().stream().map(DeferredBlock::get).toArray(net.minecraft.world.level.block.Block[]::new)).build(null));
    public static final DeferredHolder<EntityType<?>, EntityType<DropPodEntity>> POD_ENTITY =
        ENTITIES.register("drop_pod", () -> EntityType.Builder.<DropPodEntity>of(DropPodEntity::new, MobCategory.MISC)
            .sized(.75f, 1.875f).clientTrackingRange(12).updateInterval(1).build("folkways_vanilla:drop_pod"));

    private DropPodContent() {
    }

    public static ItemStack stack(PodBlock.Kind kind, String payload) {
        var item = PODS.get(kind);
        if (item == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(item.get());
        if (!payload.isEmpty()) stack.set(PAYLOAD.get(), payload);
        return stack;
    }

    public static void install(IEventBus bus) {
        if (!OptionalIntegrations.CREATE.enabled()) return;
        for (PodBlock.Kind kind : PodBlock.Kind.values()) {
            if (kind == PodBlock.Kind.EMPLACEMENT && !OptionalIntegrations.CREATE_LIBERATE.enabled()) continue;
            var block = BLOCKS.register(kind.id, () -> {
                var properties = BlockBehaviour.Properties.of().strength(3).noOcclusion().noLootTable();
                return kind == PodBlock.Kind.SUPPLY ? new PodBlock.Supply(properties) : new PodBlock(kind, properties);
            });
            POD_BLOCKS.put(kind, block);
            PODS.put(kind, ITEMS.register(kind.id, () -> {
                var properties = new Item.Properties().stacksTo(1);
                if (kind == PodBlock.Kind.SUPPLY) {
                    properties.component(DataComponents.CONTAINER,
                        ItemContainerContents.EMPTY);
                }
                return new PodItem(block.get(), properties);
            }));
        }
        bus.addListener(RegisterCapabilitiesEvent.class, event ->
            event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,
                POD_BLOCK_ENTITY.get(), (pod, side) -> pod.supplies()
                    ? new InvWrapper(pod.inventory()) : null));
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ENTITIES.register(bus);
        COMPONENTS.register(bus);
        RECIPES.register(bus);
        Vehicles.register(new LauncherVehicles());
        GateControl.install();
        io.github.izakyl.folkways.core.work.api.Seating.register(
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "crew_pod"),
            io.github.izakyl.folkways.core.work.api.Seating.SPECIFIC, new PodSeating());
        CreatePodMotion.install();
        bus.addListener(net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey().equals(net.minecraft.world.item.CreativeModeTabs.REDSTONE_BLOCKS)) {
                event.accept(LAUNCHER_ITEM.get());
                PODS.values().forEach(item -> event.accept(item.get()));
            }
        });
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) DropPodClient.install(bus);
    }
}
