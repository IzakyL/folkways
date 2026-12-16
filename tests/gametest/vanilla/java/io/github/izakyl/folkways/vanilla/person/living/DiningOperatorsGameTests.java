package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class DiningOperatorsGameTests {
    @SubscribeEvent public static void register(RegisterGameTestsEvent event) { event.register(DiningOperatorsGameTests.class); }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void tableAndCabinetRefillsBelongToDiningZone(GameTestHelper helper) {
        try (var f = new DiningGameTests.Fixture(helper)) {
            f.zone(Items.BREAD);
            f.cabinet(Items.POTION);
            f.stock(f.chair.west()).removeItem(0, 1);
            f.observeFixtureWrites();
            var goals = f.dining.goals(f.colony.view(f.level));
            helper.assertValueEqual(goals.size(), 3, "two food portions and one drink refill");
            for (var goal : goals) {
                helper.assertValueEqual(goal.facility().orElse(null), f.zone,
                    "every dining refill must carry the zone's operator assignment to the planner");
            }
        }
        helper.succeed();
    }
}
