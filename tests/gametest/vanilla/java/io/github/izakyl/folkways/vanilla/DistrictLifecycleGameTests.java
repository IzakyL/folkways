package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.BuildPresence;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictLifecycleGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictLifecycleGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void cancelledRoadCanBeRetriedAndTrimmed(GameTestHelper helper) {
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 24, 12, 64);
        fixture.road(24, true);
        UUID id = UUID.randomUUID();
        Set<Cell> area = fixture.rect(1, 1, 20, 3);
        District district = fixture.paint(id, "road", area, new CompoundTag(), "");
        Set<UUID> old = new HashSet<>();
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, id) && !fixture.district(id).filed().isEmpty();
        }, "road orders filed")).thenExecute(() -> {
            fixture.district(id).filed().values().forEach(filing -> old.add(filing.order()));
            BuildPresence.cancelDistrictOrders(fixture.colony, old);
            helper.assertTrue(fixture.district(id).filed().isEmpty(), "cancel clears all filing keys");
            DistrictGrowth.generate(fixture.level, fixture.colony, fixture.district(id), false, false, reason -> {});
        }).thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, id) && !fixture.district(id).filed().isEmpty();
        }, "cancelled road is retried")).thenExecute(() -> {
            helper.assertTrue(fixture.district(id).filed().values().stream()
                .noneMatch(filing -> old.contains(filing.order())), "retry files new orders");
            var before = fixture.district(id);
            Set<Cell> erase = fixture.rect(15, 1, 6, 3);
            helper.assertTrue(Districts.paint(fixture.level, fixture.colony, id,
                DistrictKinds.find(district.kind()).orElseThrow(), new CompoundTag(), 11, erase, true, true,
                false, "", false, Districts.Overlap.BLOCKED, reason -> {}).applied(), "erase part of road");
            Set<UUID> affected = new HashSet<>();
            before.filed().values().forEach(filing -> filing.street().ifPresent(at -> {
                if (erase.contains(new Cell(at.getX(), at.getZ()))) {
                    affected.add(filing.order());
                }
            }));
            helper.assertTrue(fixture.district(id).filed().values().stream()
                .noneMatch(filing -> affected.contains(filing.order())), "partially erased orders lose all filings");
            fixture.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void printOptionsPersistAndDeletingCancelsPrint(GameTestHelper helper) {
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 18, 18, 64);
        fixture.road(18, true);
        UUID id = UUID.randomUUID();
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:residential")).orElseThrow();
        helper.assertTrue(Districts.paint(fixture.level, fixture.colony, id, kind, new CompoundTag(), 11,
            fixture.rect(0, 1, 17, 17), false, true, false, "print", false,
            Districts.Overlap.BLOCKED, reason -> {}).applied(), "creative paint");
        District district = District.load(Reader.of(fixture.district(id).save()));
        helper.assertTrue(district.print() && !district.maintenance(), "retry options survive serialization");
        BuildPresence.pauseDistrict(fixture.colony, id, true);
        helper.startSequence().thenIdle(100).thenExecute(() -> Districts.delete(fixture.colony, id))
            .thenIdle(100).thenExecute(() -> {
                helper.assertTrue(Buildings.all(fixture.colony).stream().noneMatch(building ->
                    building.settings().getString("district:id").equals(id.toString())),
                    "deleted district does not complete queued printing");
                fixture.close();
            }).thenSucceed();
    }
}
