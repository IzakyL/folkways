package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.preview.StorageCommands;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class FolkwaysFabric implements ModInitializer {
    static final EntityType<Resident> RESIDENT = EntityType.Builder.of(Resident::new, MobCategory.CREATURE)
        .sized(0.6F, 1.8F).build("folkways_vanilla:resident");

    @Override
    public void onInitialize() {
        ColonyBook.register();
        BookSync.register();
        Registry.register(BuiltInRegistries.ENTITY_TYPE, PlatformIds.of("folkways_vanilla", "resident"), RESIDENT);
        FabricDefaultAttributeRegistry.register(RESIDENT, Resident.attributes());
        ServerLifecycleEvents.SERVER_STARTED.register(server -> Goods.forgetTags());
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) {
                Goods.forgetTags();
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> {
            var count = Commands.literal("count").requires(source -> source.hasPermission(2))
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .then(Commands.argument("item", ItemArgument.item(context)).executes(command -> {
                        var source = command.getSource();
                        var pos = BlockPosArgument.getLoadedBlockPos(command, "pos");
                        var store = ItemStorage.SIDED.find(source.getLevel(), pos, null);
                        if (store == null) {
                            source.sendFailure(Component.translatable("commands.data.block.invalid"));
                            return 0;
                        }
                        var sample = ItemArgument.getItem(command, "item").createItemStack(1, false);
                        long total = FabricStores.count(store, ItemSpec.exact(sample));
                        source.sendSuccess(() -> Component.literal(Long.toString(total)), false);
                        return (int) Math.min(Integer.MAX_VALUE, total);
                    })));
            var root = Commands.literal("folkways").requires(source -> source.hasPermission(2));
            StorageCommands.register(root, context, StockOrders::get, (item, amount) -> item.createItemStack(amount, false));
            root.then(Commands.literal("recruit").executes(command -> {
                var source = command.getSource();
                return Resident.recruit(source.getLevel(), source.getPosition());
            }));
            dispatcher.register(root.then(count));
        });
    }
}
