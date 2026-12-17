package io.github.izakyl.folkways.vanilla.supply;

import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class SupplyContent {
    private static final String NAME = "creative_supply_box";
    private static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, FolkwaysVanillaMod.ID);
    private static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, FolkwaysVanillaMod.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
        DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, FolkwaysVanillaMod.ID);
    private static final RegistryObject<Block> BLOCK = BLOCKS.register(NAME, SupplyBlock::new);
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
        bus.addListener(SupplyContent::creativeTab);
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

    private static final class SupplyBlock extends Block implements EntityBlock {
        SupplyBlock() {
            super(Properties.copy(Blocks.BARREL).strength(-1, 3600000));
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new SupplyBox(pos, state);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                InteractionHand hand, BlockHitResult hit) {
            if (!player.isCreative() || hand != InteractionHand.MAIN_HAND || !level.mayInteract(player, pos)
                    || !(level.getBlockEntity(pos) instanceof SupplyBox box)) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                var stack = player.getItemInHand(hand);
                var rules = new ArrayList<>(box.filters());
                if (stack.isEmpty()) {
                    box.configure(!box.allItems(), rules);
                } else {
                    var rule = ItemFilter.item(BuiltInRegistries.ITEM.getKey(stack.getItem()));
                    if (!rules.remove(rule) && rules.size() < SupplyBox.MOST_RULES) {
                        rules.add(rule);
                    }
                    box.configure(false, rules);
                }
                player.displayClientMessage(box.allItems() ? Component.translatable("folkways.supply.all")
                    : Component.translatable("folkways.supply.filters", rules.size()), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
