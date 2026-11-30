package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictRetryGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictRetryGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void occupiedLotWaitsForManualRetry(GameTestHelper helper) {
        // Other district tests print buildings on the shared platform at y=32.
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 18, 18, 64);
        fixture.road(18, true);
        District district = fixture.paint("residential", fixture.rect(0, 1, 17, 17));
        helper.assertValueEqual(district.plan().lots().size(), 1, "one planned lot");
        var lot = district.plan().lots().getFirst();
        var obstruction = lot.anchors().iterator().next().block().above();
        fixture.level.setBlockAndUpdate(obstruction, Blocks.OBSIDIAN.defaultBlockState());
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, district.id());
        }, "occupied lot is recorded as unfiled")).thenExecute(() -> {
            District current = Districts.all(fixture.colony).stream().filter(record -> record.id().equals(district.id()))
                .findFirst().orElseThrow();
            helper.assertTrue(current.filed().values().stream().noneMatch(filing -> filing.street().isEmpty()),
                "occupied lot not filed");
            helper.assertTrue(!current.save().contains("failed"), "failure is not persisted");
            fixture.level.setBlockAndUpdate(obstruction, Blocks.AIR.defaultBlockState());
        }).thenIdle(240).thenExecute(() -> {
            helper.assertValueEqual(DistrictGrowth.lotState(fixture.level, fixture.colony, district, lot),
                "not_filed", "removing the obstruction does not retry periodically");
            DistrictGrowth.generate(fixture.level, fixture.colony, district, false, true, reason -> {});
        }).thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return Districts.all(fixture.colony).stream().filter(record -> record.id().equals(district.id()))
                .anyMatch(record -> record.filed().values().stream().anyMatch(filing -> filing.street().isEmpty()));
        }, "manual retry files the lot")).thenExecute(fixture::close).thenSucceed();
    }
}
