package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.card.net.CardStatus;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.travel.api.Passages;
import io.github.izakyl.folkways.vanilla.fixture.facility.FacilityGateFixture;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FacilityValidityGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(FacilityValidityGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void missingControlRetainsTheDefinitionAndWithdrawsItsContributions(GameTestHelper helper) {
        var fixture = new FacilityGateFixture(helper);
        Cleanup.on(helper, fixture::close);
        fixture.install();
        fixture.powerLever();
        var facilities = DefinedFacilities.of(fixture.colony).orElseThrow();
        var definition = facilities.facilities().getFirst();
        var cell = fixture.lever.at().block(fixture.level);
        var lever = fixture.level.getBlockState(cell);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(!Passages.published(fixture.level, fixture.colony.id()).isEmpty(),
                "the working gate publishes passages");
            fixture.level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
            helper.runAfterDelay(2, () -> {
                var operating = Operations.find(fixture.colony, definition.id()).orElseThrow();
                var card = CardStatus.of(fixture.level.getServer(), fixture.colony, operating);
                helper.assertTrue(definition.invalidReason(fixture.level).isPresent() && !card.lines().isEmpty(),
                    "the missing lever is reported by the retained definition's card");
                helper.assertTrue(Passages.published(fixture.level, fixture.colony.id()).isEmpty(),
                    "the inactive facility withdraws its passages");
                fixture.level.setBlockAndUpdate(cell, lever);
                helper.runAfterDelay(2, () -> {
                    helper.assertTrue(definition.invalidReason(fixture.level).isEmpty()
                        && !Passages.published(fixture.level, fixture.colony.id()).isEmpty(),
                        "the same definition and its contributions recover automatically");
                    helper.succeed();
                });
            });
        });
    }
}
