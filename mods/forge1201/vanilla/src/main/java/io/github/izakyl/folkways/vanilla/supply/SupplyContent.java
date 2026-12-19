package io.github.izakyl.folkways.vanilla.supply;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class SupplyContent {
    public static final ResourceLocation ID = new ResourceLocation("folkways_vanilla", "supply");
    public static final ResourceLocation SOURCE = new ResourceLocation("folkways_vanilla", "creative_supply_box");
    public static final ResourceLocation TAKING = new ResourceLocation("folkways_vanilla", "taking_supplies");
    private static final String NAME = "creative_supply_box";
    private static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, FolkwaysVanillaMod.ID);
    private static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, FolkwaysVanillaMod.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
        DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, FolkwaysVanillaMod.ID);
    private static final RegistryObject<Block> BLOCK = BLOCKS.register(NAME,
        () -> new SupplyBlock(BlockBehaviour.Properties.copy(Blocks.BARREL).strength(-1, 3600000)));
    private static final RegistryObject<SupplyItem> ITEM =
        ITEMS.register(NAME, () -> new SupplyItem(BLOCK.get(), new Item.Properties()));
    static final RegistryObject<BlockEntityType<SupplyBox>> BLOCK_ENTITY =
        ENTITIES.register(NAME, () -> BlockEntityType.Builder.of(SupplyBox::new, BLOCK.get()).build(null));

    private SupplyContent() {
    }

    public static void install(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        PlayChannel.listen(bus, SupplyNetwork::register);
        bus.addListener(SupplyContent::creativeTab);
        bus.addListener(SupplyContent::declare);
        bus.addListener(SupplyContent::enroll);
    }

    private static void declare(Declaring event) {
        event.colony(ID, scope -> {
            scope.activeWhileHeld(SOURCE);
            SupplyPresence state = new SupplyPresence(scope.colony(), scope.server());
            scope.share(state);
            scope.watch(SOURCE, state);
            scope.tick(state::tick);
            scope.closed(state::closed);
        });
    }

    private static void enroll(Registering event) {
        event.holding(SOURCE, colony -> colony.service(ID, SupplyPresence.class).map(state -> state));
        event.enrollment(ID, new Enrollment(List.of(new Delegation(SOURCE,
            new Shape.Block(state -> state.is(BLOCK.get())), ITEM.getId())), Schema.none()));
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(ITEM.get());
        }
    }

    // The stock request specifies a quantity and item, never arbitrary item NBT.
    public static ItemStack withdraw(SupplyBox box, ItemStack order) {
        ItemStack stack = new ItemStack(order.getItem(), Math.min(order.getCount(), order.getMaxStackSize()));
        if (!box.allows(stack.getItem()) || !ItemStack.isSameItemSameTags(order, stack)) {
            return ItemStack.EMPTY;
        }
        box.generated(stack);
        return stack;
    }
}
