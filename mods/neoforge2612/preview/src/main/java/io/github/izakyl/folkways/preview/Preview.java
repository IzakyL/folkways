package io.github.izakyl.folkways.preview;

import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod("folkways_preview")
public final class Preview {
    private static final DeferredRegister.Entities ENTITIES = DeferredRegister.createEntities("folkways_preview");
    static final DeferredHolder<EntityType<?>, EntityType<Resident>> RESIDENT = ENTITIES.registerEntityType(
        "resident", Resident::new, MobCategory.CREATURE, builder -> builder.sized(0.6F, 1.8F));

    public Preview(IEventBus bus) {
        ENTITIES.register(bus);
        ColonyBook.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(RESIDENT.get(), Resident.attributes().build()));
        NeoForge.EVENT_BUS.addListener(Preview::register);
    }

    private static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("folkways").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
        StorageCommands.register(root, event.getBuildContext(), StockOrders::get,
            (item, count) -> item.createItemStack(count));
        root.then(Commands.literal("count")
            .then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("item", ItemArgument.item(event.getBuildContext())).executes(command -> {
                    var source = command.getSource();
                    var pos = BlockPosArgument.getLoadedBlockPos(command, "pos");
                    var container = Containers.at(source.getLevel(), pos);
                    if (container.isEmpty()) {
                        source.sendFailure(Component.translatable("commands.data.block.invalid"));
                        return 0;
                    }
                    var sample = ItemArgument.getItem(command, "item").createItemStack(1);
                    long count = Goods.countIn(container.get(), ItemSpec.exact(sample));
                    source.sendSuccess(() -> Component.literal(Long.toString(count)), false);
                    return (int) Math.min(Integer.MAX_VALUE, count);
                }))));
        root.then(Commands.literal("recruit").executes(command -> {
            var source = command.getSource();
            return Resident.recruit(source.getLevel(), source.getPosition());
        }));
        event.getDispatcher().register(root);
    }
}
