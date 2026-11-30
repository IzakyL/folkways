package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.vanilla.DistrictGrowthGameTests.Fixture;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictRailwayGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictRailwayGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_railway_rollingTerrain")
    public static void rollingTerrain(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 140);
        Cleanup.on(helper, fixture::close);
        int length = 150;
        BlockPos origin = fixture.origin;
        // The batch runner unforces these chunks before spawning the next tests. Releasing them in a
        // Cleanup listener instead would also unforce newly spawned tests that overlap our extended fixture.
        for (int x = (origin.getX() - 18) >> 4; x <= (origin.getX() + 18) >> 4; x++) {
            for (int z = (origin.getZ() - 22) >> 4; z <= (origin.getZ() + length + 22) >> 4; z++) {
                fixture.level.setChunkForced(x, z, true);
            }
        }
        DistrictRoadGameTests.terrain(fixture, length, z -> {
            int wave = (z + 1) % 38;
            return wave < 19 ? wave / 6 : 1 + (38 - wave) / 6;
        }, z -> false);
        List<String> reports = new ArrayList<>();
        var railway = DistrictRoadGameTests.paint(fixture, "railway",
            Districts.polyline(List.of(new Cell(0, 0), new Cell(0, length - 1)), 3), reports::add);
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> !DistrictGrowth.generating(fixture.colony, railway.id()),
                "railway finished"))
            .thenExecute(() -> {
                helper.assertTrue(reports.isEmpty(), "no railway drawing refused: " + reports);
                BlockPos previous = null;
                for (int z = 0; z < length; z++) {
                    BlockPos at = null;
                    for (int y = -8; y <= 10; y++) {
                        BlockPos candidate = fixture.origin.offset(0, y, z);
                        String block = BuiltInRegistries.BLOCK.getKey(fixture.level.getBlockState(candidate)
                            .getBlock()).toString();
                        if (block.equals("create:track") || block.equals("create:fake_track")) {
                            at = candidate;
                            break;
                        }
                    }
                    helper.assertTrue(at != null, "track at z=" + z);
                    helper.assertTrue(previous == null || Math.abs(at.getY() - previous.getY()) <= 1,
                        "track has no height gap between " + previous + " and " + at);
                    previous = at;
                }
            }).thenSucceed();
    }
}
