package io.github.izakyl.folkways.vanilla.cookery.tools;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyRegistry;
import io.github.izakyl.folkways.core.inventory.api.InventorySnapshot;
import io.github.izakyl.folkways.core.inventory.internal.InventoryObservations;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.internal.Commit;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.cookery.CookeryContent;
import io.github.izakyl.folkways.vanilla.cookery.CookeryPresence;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.living.DiningTables;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ToolReturnDiningGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ToolReturnDiningGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void toolReturnsIgnoreDiningDisplaysAndStayNearTheKitchen(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        BlockPos table = helper.absolutePos(new BlockPos(4, 2, 4));
        BlockPos chair = table.south();
        BlockPos utensils = table.west(3);
        BlockPos distant = table.east(4);
        for (BlockPos floor : BlockPos.betweenClosed(table.offset(-4, -1, -3), table.offset(5, -1, 3))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            for (int up = 1; up <= 3; up++) {
                level.setBlockAndUpdate(floor.above(up), Blocks.AIR.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(table, ModBlocks.TABLE_OAK.get().defaultBlockState());
        level.setBlockAndUpdate(chair, ModBlocks.CHAIR_OAK.get().defaultBlockState());
        level.setBlockAndUpdate(utensils, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(distant, Blocks.CHEST.defaultBlockState());
        WorldPos tableAt = WorldPos.of(level, table);
        WorldPos utensilsAt = WorldPos.of(level, utensils);
        WorldPos distantAt = WorldPos.of(level, distant);
        var chest = Containers.at(level, utensils).orElseThrow();
        ItemStack shovel = new ItemStack(ModItems.KITCHEN_SHOVEL.get());
        chest.setItem(0, shovel.copy());

        var body = PersonBody.RESIDENT.get().create(level);
        body.setNoAi(true);
        body.moveTo(utensils.getX() + 0.5, utensils.getY(), utensils.getZ() + 1.5);
        level.addFreshEntity(body);
        var registry = ColonyRegistry.get(level.getServer());
        var data = registry.mint(level.getServer());
        var colony = data.works();
        try {
            colony.hold(body.kind().id(), Claimed.Entity.of(body)).orElseThrow();
            // Publish the actual dining adapter's endpoint, as the dining zone's survey does.
            // The inventory index must observe the display without enrolling it as ordinary storage.
            var dining = Class.forName("io.github.izakyl.folkways.vanilla.person.living.DiningInventory");
            var update = dining.getDeclaredMethod("update", Colony.class, net.minecraft.server.level.ServerLevel.class,
                List.class, boolean.class);
            update.setAccessible(true);
            update.invoke(null, colony, level, List.of(tableAt), true);
            colony.stores(CookeryContent.ID, level.dimension(), List.of(distantAt, utensilsAt));
            InventoryObservations.publish(data, level);

            var display = colony.inventory().snapshot().store(tableAt)
                .orElseThrow(() -> new AssertionError("the dining endpoint must be discovered"));
            helper.assertValueEqual(display.state(), InventorySnapshot.State.OBSERVED,
                "the real dining display is in the inventory observation");
            helper.assertFalse(display.labor(), "the dining display is not a colony storage endpoint");
            helper.assertFalse(display.approach().taking().isEmpty(), "the display has accessible footings");
            helper.assertFalse(DiningTables.inventory(level, table).orElseThrow().canPlaceItem(0, shovel),
                "a native dining display cannot accept kitchen tools");

            var tools = colony.service(CookeryContent.ID, CookeryPresence.class)
                .orElseThrow(() -> new AssertionError("Cookery service must be available")).tools();
            helper.assertValueEqual(tools.stock.destinations(level, shovel).stream()
                .map(ToolStock.Destination::at).collect(java.util.stream.Collectors.toSet()),
                Set.of(utensilsAt, distantAt), "only the actual stores offer return destinations");

            ItemSpec family = ItemSpec.of(shovel.getItem());
            var stock = tools.stock.read(level, family);
            UUID work = UUID.randomUUID();
            tools.pool.request(colony.id(), work, family, stock.inventory());
            var lease = tools.pool.reserve(colony.id(), work, family, body.id(), stock.inventory())
                .orElseThrow(() -> new AssertionError("the physical shovel must be available for borrowing"));
            var source = stock.sources().get(lease.tool());
            var worker = TestWorker.of(body);
            var borrow = new ToolAction.Borrow(tools, lease, source, Optional.empty());
            helper.assertTrue(Commit.run(level, borrow, worker) instanceof Outcome.Done,
                "the actual shovel is borrowed from the utensils chest");
            InventoryObservations.publish(data, level);
            var target = tools.destination(level, lease, shovel)
                .orElseThrow(() -> new AssertionError("the physical loan needs a return destination"));
            helper.assertValueEqual(target.at(), utensilsAt, "a nearby chest wins over distant ordinary storage");
            helper.assertTrue(Commit.run(level, new ToolAction.Return(tools, lease, target), worker) instanceof Outcome.Done,
                "the private return action settles the loan");
            helper.assertTrue(ItemStack.isSameItemSameComponents(chest.getItem(0), shovel),
                "the same shovel returns to the utensils chest");
            helper.assertTrue(body.pack().isEmpty(), "the cook is free of the physical loan");
            helper.assertTrue(DiningTables.inventory(level, table).orElseThrow().isEmpty(),
                "no tool is deposited on the dining table");
        } finally {
            registry.raze(level.getServer(), data.colonyId());
            body.discard();
        }
        helper.succeed();
    }
}
