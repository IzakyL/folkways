package io.github.izakyl.folkways.vanilla.supply;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.vanilla.VanillaItems;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class SupplyContent {
    public static final ResourceLocation ID = PlatformIds.of("folkways_vanilla", "supply");
    public static final ResourceLocation SOURCE = PlatformIds.of("folkways_vanilla", "creative_supply_box");
    public static final ResourceLocation TAKING = PlatformIds.of("folkways_vanilla", "taking_supplies");
    private static final SupplyBlock BOX = new SupplyBlock(VanillaItems.barrel().strength(-1, 3600000));
    private static final BlockEntityType<SupplyBox> TYPE = FabricBlockEntityTypeBuilder.create(SupplyBox::new, BOX).build();
    public static final Supplier<SupplyBlock> BLOCK = () -> BOX;
    public static final Supplier<BlockEntityType<SupplyBox>> BLOCK_ENTITY = () -> TYPE;

    private SupplyContent() {
    }

    public static void install() {
        Registry.register(BuiltInRegistries.BLOCK, SOURCE, BOX);
        Registry.register(BuiltInRegistries.ITEM, SOURCE, new SupplyItem(BOX, new Item.Properties()));
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SOURCE, TYPE);
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
            .register(entries -> entries.accept(BOX));
        PlayChannel.listen(SupplyNetwork::register);
        PlatformModEvent.listen(Declaring.class, SupplyPresence::declare);
        PlatformModEvent.listen(Registering.class, SupplyPresence::enroll);
    }
}
