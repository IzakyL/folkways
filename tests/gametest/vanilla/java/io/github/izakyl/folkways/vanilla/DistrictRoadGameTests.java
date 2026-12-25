package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictReach;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.vanilla.DistrictGrowthGameTests.Fixture;
import io.github.izakyl.folkways.core.work.support.walk.Walking;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Roads, walls and the bridges a road needs, painted as bands and drawn along their centre lines. */
@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictRoadGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictRoadGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_roadBridgesRiver")
    public static void roadBridgesRiver(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 140);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 40, x -> 0, x -> x >= 15 && x < 25);
        District road = paint(fixture, "road", List.of(new Cell(0, 0), new Cell(0, 39)), 3);
        BlockPos origin = fixture.origin;
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> filed(fixture, road).size()
                == road.plan().roads().size(), "every road cell filed"))
            .thenExecute(() -> {
                helper.assertTrue(fixture.buildingCount("arch_bridge") >= 1, "the river is bridged");
                Map<Integer, BlockPos> line = centre(fixture, road);
                for (int x = 15; x < 25; x++) {
                    BlockPos at = line.get(origin.getZ() + x);
                    helper.assertTrue(at.getY() >= origin.getY(), "the way over the river stands clear of it at " + at);
                    helper.assertTrue(fixture.level.getFluidState(at.below()).isEmpty()
                        && fixture.level.getFluidState(at).isEmpty(), "the deck is dry at " + at);
                }
                assertWalks(fixture, line, origin.getZ(), origin.getZ() + 39);
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_roadBridgesRiverBelowItsBanks")
    public static void roadBridgesRiverBelowItsBanks(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 140);
        Cleanup.on(helper, fixture::close);
        // A low shore either side of the water, and the land behind it a block higher than the bridge's ends.
        terrain(fixture, 40, x -> x < 13 || x >= 27 ? 1 : 0, x -> x >= 15 && x < 25);
        District road = paint(fixture, "road", List.of(new Cell(0, 0), new Cell(0, 39)), 3);
        BlockPos origin = fixture.origin;
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> filed(fixture, road).size()
                == road.plan().roads().size(), "every road cell filed"))
            .thenExecute(() -> {
                helper.assertTrue(fixture.buildingCount("arch_bridge") >= 1, "the river is bridged");
                Map<Integer, BlockPos> line = centre(fixture, road);
                for (int x = 15; x < 25; x++) {
                    BlockPos at = line.get(origin.getZ() + x);
                    helper.assertTrue(fixture.level.getFluidState(at.below()).isEmpty()
                        && fixture.level.getFluidState(at).isEmpty(), "the deck is dry at " + at);
                }
                assertWalks(fixture, line, origin.getZ(), origin.getZ() + 39);
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_roadBridgesNarrowBanks")
    public static void roadBridgesNarrowBanks(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 140);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 40, x -> 0, x -> x >= 15 && x < 25);
        // The bridge can land on a three-cell-wide spit, although its decorative apron would land in water.
        for (int z = 0; z < 40; z++) {
            for (int x : new int[]{-2, 2}) {
                fixture.level.setBlock(fixture.origin.offset(x, -1, z), Blocks.WATER.defaultBlockState(), 2);
            }
        }
        List<String> refusals = new ArrayList<>();
        District road = paint(fixture, "road", Districts.polyline(List.of(new Cell(0, 0), new Cell(0, 39)), 3),
            refusals::add);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, road.id());
        }, "road printed")).thenExecute(() -> {
            helper.assertTrue(refusals.isEmpty(), "the narrow bridgeheads are usable: " + refusals);
            helper.assertTrue(fixture.buildingCount("arch_bridge") >= 1, "the river is bridged");
            helper.assertTrue(filed(fixture, road).size() == road.plan().roads().size(), "every road cell filed");
            Map<Integer, BlockPos> line = centre(fixture, road);
            assertWalks(fixture, line, fixture.origin.getZ(), fixture.origin.getZ() + 39);
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_roadBridgesGap")
    public static void roadBridgesGap(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 260);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 40, x -> x >= 17 && x < 23 ? -12 : 0, x -> false);
        District road = paint(fixture, "road", List.of(new Cell(0, 0), new Cell(0, 39)), 3);
        BlockPos origin = fixture.origin;
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> filed(fixture, road).size()
                == road.plan().roads().size(), "every road cell filed"))
            .thenExecute(() -> {
                helper.assertTrue(fixture.buildingCount("arch_bridge") >= 1, "the gap is bridged");
                Map<Integer, BlockPos> line = centre(fixture, road);
                for (int x = 17; x < 23; x++) {
                    helper.assertTrue(line.get(origin.getZ() + x).getY() >= origin.getY() - 1,
                        "the way spans the gap rather than dropping into it at x=" + x);
                }
                assertWalks(fixture, line, origin.getZ(), origin.getZ() + 39);
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_shortRoad")
    public static void shortRoad(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 140);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 4, x -> 0, x -> false);
        List<String> refusals = new ArrayList<>();
        District road = paint(fixture, "road", Set.of(new Cell(0, 0), new Cell(0, 1)), refusals::add);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, road.id());
        }, "short road printed")).thenExecute(() -> {
            helper.assertTrue(refusals.isEmpty(), "adjacent road points draw without refusal: " + refusals);
            helper.assertTrue(filed(fixture, road).size() == road.plan().roads().size(),
                "both cells of a short road are filed");
            helper.assertTrue(fixture.buildingCount(":road") == 1, "the short road was printed");
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_roadClimbsHillInWalkableSteps")
    public static void roadClimbsHillInWalkableSteps(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 170);
        Cleanup.on(helper, fixture::close);
        // Up one block in two to a plateau, then down one block a block: the far side is steeper than a road climbs.
        terrain(fixture, 44, x -> x < 8 ? 0 : x < 20 ? (x - 7) / 2 : x < 26 ? 6 : x < 32 ? 6 - (x - 25) : 0,
            x -> false);
        District road = paint(fixture, "road", List.of(new Cell(0, 0), new Cell(0, 43)), 3);
        BlockPos origin = fixture.origin;
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> filed(fixture, road).size()
                == road.plan().roads().size(), "every road cell filed"))
            .thenExecute(() -> {
                Map<Integer, BlockPos> line = centre(fixture, road);
                for (int x = 1; x < 44; x++) {
                    BlockPos before = line.get(origin.getZ() + x - 1);
                    BlockPos at = line.get(origin.getZ() + x);
                    helper.assertTrue(Math.abs(at.getY() - before.getY()) <= 1,
                        "no step higher than a stride between " + before + " and " + at);
                    helper.assertTrue(Footing.withFeetAt(fixture.level, at) || DistrictReach.onHalfStep(fixture.level, at),
                        "the road can be stood on at " + at);
                }
                helper.assertTrue(line.get(origin.getZ() + 23).getY() >= origin.getY() + 4, "the road goes over the hill");
                assertWalks(fixture, line, origin.getZ(), origin.getZ() + 43);
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_steep")
    public static void steepRoadIsDrawnWithoutRefusal(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 140);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 14, x -> Math.min(x, 11), x -> false);
        List<String> refusals = new ArrayList<>();
        District road = paint(fixture, "road", Districts.polyline(List.of(new Cell(0, 0), new Cell(0, 13)), 3),
            refusals::add);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, road.id());
        }, "steep road drawn")).thenExecute(() -> {
            helper.assertTrue(refusals.isEmpty(), "no drawing refusal: " + refusals);
            assertWalks(fixture, centre(fixture, road), fixture.origin.getZ(), fixture.origin.getZ() + 13);
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_lakeside")
    public static void lakesideRoadAndTownDrawWithoutRefusal(GameTestHelper helper) {
        var fixture = new Fixture(helper, 60, 40, 180);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 60, x -> 0, x -> false, 65);
        // The eastern side of the painted road and town is a lake with a shallow shore.
        // Leave a solid bank at the far end of the fixture, so water cannot flow down onto later tests.
        for (int x = 12; x < 45; x++) {
            for (int z = 0; z < 60; z++) {
                for (int y = -3; y < 0; y++) {
                    fixture.level.setBlock(fixture.origin.offset(x, y, z), Blocks.WATER.defaultBlockState(), 2);
                }
            }
        }
        List<String> refusals = new ArrayList<>();
        District road = paint(fixture, "road", Districts.polyline(List.of(new Cell(10, 4), new Cell(10, 50)), 5),
            refusals::add);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, road.id());
        }, "lakeside road printed")).thenExecute(() -> {
            Set<Cell> band = new java.util.HashSet<>();
            // The town stops at the shore; painting into the lake now requires a Clearing.
            for (int x = -29; x <= 11; x++) {
                for (int z = 5; z <= 48; z++) {
                    band.add(new Cell(x, z));
                }
            }
            paint(fixture, "residential", band, refusals::add);
        }).thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return Districts.all(fixture.colony).stream().noneMatch(district ->
                DistrictGrowth.generating(fixture.colony, district.id()));
        }, "lakeside town printed")).thenExecute(() -> {
            helper.assertTrue(!refusals.contains("drawing_failed"), "no drawing refusal: " + refusals);
            helper.assertTrue(!filed(fixture, road).isEmpty(), "road printed");
            helper.assertTrue(Districts.all(fixture.colony).stream().filter(district ->
                district.kind().getPath().equals("residential")).anyMatch(district -> !district.filed().isEmpty()),
                "town streets and lots filed");
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_snapshot")
    public static void originalGroundSurvivesSettingsChange(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 200);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 30, x -> 0, x -> false);
        List<String> refusals = new ArrayList<>();
        District road = paint(fixture, "road", Districts.polyline(List.of(new Cell(0, 0), new Cell(0, 29)), 5),
            refusals::add);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper,
            () -> !DistrictGrowth.generating(fixture.colony, road.id()), "road printed"))
            .thenExecute(() -> {
                CompoundTag knobs = new CompoundTag();
                knobs.putInt("spacing", 6);
                var kind = DistrictKinds.find(road.kind()).orElseThrow();
                var result = Districts.paintSurfaces(fixture.level, fixture.colony, road.id(), kind,
                    knobs, road.seed(), road.cells(), false, true, false, "print", false, refusals::add);
                helper.assertTrue(result.applied(), "settings updated");
            }).thenWaitUntil(AsyncWait.until(helper,
                () -> !DistrictGrowth.generating(fixture.colony, road.id()), "settings redraw finished"))
            .thenExecute(() -> {
                District after = Districts.all(fixture.colony).stream().filter(district -> district.id().equals(road.id()))
                    .findFirst().orElseThrow();
                helper.assertTrue(refusals.isEmpty(), "no refusals: " + refusals);
                helper.assertTrue(!road.terrain().isEmpty() && road.terrain().equals(after.terrain()),
                    "the persisted snapshot is unchanged by settings or printing");
                helper.assertValueEqual(after.terrain(), District.load(
                    io.github.izakyl.folkways.core.base.persist.Reader.of(after.save())).terrain(), "snapshot round trip");
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_roadHasKerbsAndLights")
    public static void roadHasKerbsAndLights(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 200);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 30, x -> 0, x -> false);
        District road = paint(fixture, "road", List.of(new Cell(0, 0), new Cell(0, 29)), 5);
        BlockPos origin = fixture.origin;
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> filed(fixture, road).size()
                == road.plan().roads().size(), "every road cell filed"))
            .thenExecute(() -> {
                BlockPos middle = origin.offset(0, -1, 15);
                helper.assertTrue(fixture.level.getBlockState(middle).is(Blocks.STONE_BRICKS),
                    "the road is paved with its surface: " + fixture.level.getBlockState(middle));
                for (int side : new int[]{-2, 2}) {
                    BlockState edge = fixture.level.getBlockState(middle.offset(side, 0, 0));
                    helper.assertTrue(edge.is(Blocks.POLISHED_ANDESITE), "the road is kerbed: " + edge);
                }
                int lamps = 0;
                for (BlockPos at : BlockPos.betweenClosed(origin.offset(-5, 0, 0), origin.offset(5, 6, 29))) {
                    if (fixture.level.getBlockState(at).is(Blocks.LANTERN)) {
                        lamps++;
                    }
                }
                helper.assertTrue(lamps >= 2, "the road is lit along its length: " + lamps);
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_wallRaisesGateWhereRoadCrosses")
    public static void wallRaisesGateWhereRoadCrosses(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 230);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 40, x -> 0, x -> false, 18);
        District road = paint(fixture, "road", List.of(new Cell(0, 0), new Cell(0, 39)), 3);
        BlockPos origin = fixture.origin;
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> filed(fixture, road).size()
                == road.plan().roads().size(), "road filed"))
            .thenExecute(() -> paint(fixture, "wall", List.of(new Cell(-12, 19), new Cell(12, 19)), 3))
            .thenWaitUntil(AsyncWait.until(helper, () -> fixture.buildingCount("city_wall") >= 1
                && Districts.all(fixture.colony).stream().noneMatch(district ->
                    DistrictGrowth.generating(fixture.colony, district.id())), "wall raised"))
            .thenExecute(() -> {
                Map<Integer, BlockPos> line = centre(fixture, road);
                BlockPos gate = line.get(origin.getZ() + 19);
                for (int y = 0; y < 3; y++) {
                    helper.assertTrue(Footing.isPassable(fixture.level, gate.above(y)),
                        "the gate passage is open at " + gate.above(y));
                }
                helper.assertTrue(fixture.level.getBlockState(origin.offset(8, 3, 19)).isSolid(),
                    "the wall stands either side of the gate");
                assertWalks(fixture, line, origin.getZ(), origin.getZ() + 39);
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_roadAcrossStandingWallKeepsHeight")
    public static void roadAcrossStandingWallKeepsHeight(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 250);
        Cleanup.on(helper, fixture::close);
        BlockPos origin = fixture.origin;
        // The runner releases forced chunks before spawning the next batch. A Cleanup listener runs
        // after that spawn and would unforce overlapping chunks belonging to the next test.
        for (int x = (origin.getX() - 70) >> 4; x <= (origin.getX() + 70) >> 4; x++) {
            for (int z = (origin.getZ() - 16) >> 4; z <= (origin.getZ() + 55) >> 4; z++) {
                fixture.level.setChunkForced(x, z, true);
            }
        }
        terrain(fixture, 40, x -> 0, x -> false, 70);
        District wall = paint(fixture, "wall", List.of(new Cell(-60, 19), new Cell(60, 19)), 3);
        Map<BlockPos, Integer> heights = new HashMap<>();
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> fixture.buildingCount("city_wall") >= 1
                && !DistrictGrowth.generating(fixture.colony, wall.id()), "wall printed"))
            .thenExecute(() -> {
                // The gatehouse replaces nearby towers and their connecting walks. Check both curtains
                // beyond the adjoining unchanged towers, including their whole painted width.
                for (int x = -60; x <= 60; x++) {
                    if (Math.abs(x) < 40) {
                        continue;
                    }
                    for (int z = 18; z <= 20; z++) {
                        BlockPos at = origin.offset(x, 0, z);
                        int height = wallTop(fixture, at);
                        helper.assertTrue(height > origin.getY() + 3, "wall stands at " + at);
                        heights.put(at, height);
                    }
                }
                paint(fixture, "road", List.of(new Cell(0, 0), new Cell(0, 39)), 5);
            }).thenWaitUntil(AsyncWait.until(helper, () -> Districts.all(fixture.colony).stream().noneMatch(district ->
                DistrictGrowth.generating(fixture.colony, district.id())), "crossing printed"))
            .thenExecute(() -> {
                BlockPos gate = origin.south(19);
                for (int y = 0; y < 3; y++) {
                    helper.assertTrue(Footing.isPassable(fixture.level, gate.above(y)), "gate passage is open");
                }
                helper.assertTrue(wallTop(fixture, gate) > origin.getY() + 7, "gatehouse stands over the crossing");
                heights.forEach((at, height) -> helper.assertValueEqual(wallTop(fixture, at), height,
                    "wall top unchanged at " + at));
            }).thenSucceed();
    }

    private static int wallTop(Fixture fixture, BlockPos at) {
        BlockPos top = at.above(24);
        while (top.getY() > at.getY() && fixture.level.getBlockState(top).isAir()) {
            top = top.below();
        }
        return top.getY();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_bentWallIgnoresShortSpur")
    public static void bentWallIgnoresShortSpur(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 250);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 40, x -> 0, x -> false, 30);
        District road = paint(fixture, "road", List.of(new Cell(0, 0), new Cell(0, 39)), 3);
        List<String> reports = new ArrayList<>();
        District[] wall = new District[1];
        BlockPos origin = fixture.origin;
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> filed(fixture, road).size()
                == road.plan().roads().size(), "road filed"))
            .thenExecute(() -> {
                Set<Cell> band = new HashSet<>(Districts.polyline(
                    List.of(new Cell(-15, 0), new Cell(-15, 28), new Cell(22, 28)), 3));
                // Thinning this extra paint leaves an eight-block strand at the junction, too short for a wall.
                band.addAll(Districts.polyline(List.of(new Cell(-15, 13), new Cell(-7, 13)), 3));
                wall[0] = paint(fixture, "wall", band, reports::add);
            })
            .thenWaitUntil(AsyncWait.until(helper, () -> !DistrictGrowth.generating(fixture.colony, wall[0].id()),
                "bent wall finished"))
            .thenExecute(() -> {
                helper.assertTrue(reports.isEmpty(), "no wall drawing refused: " + reports);
                Set<Cell> filed = new HashSet<>();
                for (BlockPos at : filed(fixture, wall[0])) {
                    filed.add(new Cell(at.getX(), at.getZ()));
                }
                helper.assertTrue(filed.containsAll(wall[0].plan().roads()), "every painted wall cell filed");
                helper.assertValueEqual(fixture.buildingCount("city_wall"), 1L, "one continuous wall drawing");
                for (int z = 0; z <= 28; z++) {
                    helper.assertTrue(fixture.level.getBlockState(origin.offset(-15, 3, z)).isSolid(),
                        "the first wall run stands at z=" + z);
                }
                for (int x = -15; x <= 22; x++) {
                    if (Math.abs(x) > 4) {
                        helper.assertTrue(fixture.level.getBlockState(origin.offset(x, 3, 28)).isSolid(),
                            "the second wall run stands at x=" + x);
                    }
                }
                BlockPos gate = centre(fixture, road).get(origin.getZ() + 28);
                for (int y = 0; y < 3; y++) {
                    helper.assertTrue(Footing.isPassable(fixture.level, gate.above(y)), "the gate is open");
                }
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_wallKeepsNearRightAngle")
    public static void wallKeepsNearRightAngle(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 250);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 40, x -> 0, x -> false, 40);
        // The first stroke leans two blocks west before turning east. Its thinned corner turns just past
        // square, but dropping the corner draws a diagonal across the unpainted ground instead of both walls.
        List<String> reports = new ArrayList<>();
        District wall = paint(fixture, "wall", Districts.polyline(
            List.of(new Cell(-17, 0), new Cell(-19, 32), new Cell(30, 32)), 3), reports::add);
        BlockPos origin = fixture.origin;
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> !DistrictGrowth.generating(fixture.colony, wall.id()),
                "near-right-angle wall finished"))
            .thenExecute(() -> {
                helper.assertTrue(reports.isEmpty(), "no wall drawing refused: " + reports);
                helper.assertValueEqual(fixture.buildingCount("city_wall"), 1L, "one continuous wall drawing");
                for (int z = 0; z <= 32; z++) {
                    int x = (int) Math.round(-17 - 2.0 * z / 32);
                    helper.assertTrue(fixture.level.getBlockState(origin.offset(x - 1, 3, z)).isSolid()
                        || fixture.level.getBlockState(origin.offset(x, 3, z)).isSolid()
                        || fixture.level.getBlockState(origin.offset(x + 1, 3, z)).isSolid(),
                        "the west wall stands at z=" + z);
                }
                for (int x = -19; x <= 30; x++) {
                    helper.assertTrue(fixture.level.getBlockState(origin.offset(x, 3, 32)).isSolid(),
                        "the south wall stands at x=" + x);
                }
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_longWallIsContinuous")
    public static void longWallIsContinuous(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 240);
        Cleanup.on(helper, fixture::close);
        int length = 421;
        BlockPos origin = fixture.origin;
        // The batch runner unforces these chunks before spawning the next tests. Releasing them in a
        // Cleanup listener instead would also unforce newly spawned tests that overlap our extended fixture.
        for (int x = (origin.getX() - 18) >> 4; x <= (origin.getX() + 18) >> 4; x++) {
            for (int z = (origin.getZ() - 22) >> 4; z <= (origin.getZ() + length + 22) >> 4; z++) {
                fixture.level.setChunkForced(x, z, true);
            }
        }
        terrain(fixture, length, x -> 0, x -> false);
        District wall = paint(fixture, "wall", List.of(new Cell(0, 0), new Cell(0, length - 1)), 3);
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> !DistrictGrowth.generating(fixture.colony, wall.id())
                && fixture.buildingCount("city_wall") > 0, "long wall printed"))
            .thenExecute(() -> {
                helper.assertValueEqual(fixture.buildingCount("city_wall"), 1L, "one continuous wall drawing");
                int towers = 0;
                boolean previousTower = false;
                for (int z = 0; z < length; z++) {
                    BlockPos at = origin.south(z);
                    helper.assertTrue(fixture.level.getBlockState(at.above(3)).isSolid(),
                        "wall body continuous at " + at);
                    BlockState lower = fixture.level.getBlockState(at.above(6));
                    BlockState upper = fixture.level.getBlockState(at.above(7));
                    // Both the tower's trim and the curtain's half-block deck carry the walk.
                    helper.assertTrue(walkBlock(lower) || walkBlock(upper),
                        "wall walk stays within one block of its height at " + at);
                    boolean tower = fixture.level.getBlockState(at.east(3).above(3)).isSolid();
                    if (tower && !previousTower) {
                        towers++;
                    }
                    previousTower = tower;
                }
                helper.assertValueEqual(towers, 22, "only the two end towers and regularly spaced towers");
            }).thenSucceed();
    }

    private static boolean walkBlock(BlockState state) {
        return state.is(Blocks.SMOOTH_STONE) || state.is(Blocks.SMOOTH_STONE_SLAB)
            || state.is(Blocks.POLISHED_ANDESITE) || state.is(Blocks.POLISHED_ANDESITE_SLAB);
    }

    static void terrain(Fixture fixture, int length, IntUnaryOperator rise,
            java.util.function.IntPredicate river) {
        terrain(fixture, length, rise, river, 10);
    }

    /** Ground along z from the fixture's origin: a surface rise at each x, stone under it, and water where wanted. */
    private static void terrain(Fixture fixture, int length, IntUnaryOperator rise,
            java.util.function.IntPredicate river, int across) {
        var level = fixture.level;
        BlockPos origin = fixture.origin;
        // The ground is the test's own; it goes when the test does, so no later test finds it overhead.
        Cleanup.on(fixture.helper, () -> {
            for (BlockPos at : BlockPos.betweenClosed(origin.offset(-across - 8, -16, -22),
                    origin.offset(across + 8, 24, length + 22))) {
                level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
            }
        });
        for (int x = -14; x < length + 14; x++) {
            int lift = x < 0 || x >= length ? rise.applyAsInt(x < 0 ? 0 : length - 1) : rise.applyAsInt(x);
            boolean wet = x >= 0 && x < length && river.test(x);
            for (int z = -across; z <= across; z++) {
                for (int y = -16; y <= 12; y++) {
                    BlockPos at = origin.offset(z, y, x);
                    BlockState state;
                    if (wet) {
                        state = y < -5 ? Blocks.STONE.defaultBlockState() : y == -5 ? Blocks.SAND.defaultBlockState()
                            : y < 0 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                    } else if (y < lift - 3) {
                        state = Blocks.STONE.defaultBlockState();
                    } else if (y < lift - 1) {
                        state = Blocks.DIRT.defaultBlockState();
                    } else if (y == lift - 1) {
                        state = Blocks.GRASS_BLOCK.defaultBlockState();
                    } else {
                        state = Blocks.AIR.defaultBlockState();
                    }
                    level.setBlock(at, state, 2);
                }
            }
        }
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_wallPatternSettings")
    public static void wallPatternSettings(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 200);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 40, x -> 0, x -> false);
        CompoundTag knobs = new CompoundTag();
        knobs.putInt("height", 10);
        knobs.putInt("spacing", 0);
        // Width is not a setting: the painted band supplies thickness.
        District wall = paint(fixture, "wall", Districts.polyline(
            List.of(new Cell(0, 0), new Cell(0, 39)), 7), knobs, reason -> {});
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper,
            () -> !DistrictGrowth.generating(fixture.colony, wall.id())
                && fixture.buildingCount("city_wall") > 0, "wall printed"))
            .thenExecute(() -> {
                BlockPos middle = fixture.origin.south(19);
                helper.assertTrue(fixture.level.getBlockState(middle.above(9)).isSolid(),
                    "the curtain is taller than the default wall");
                helper.assertTrue(fixture.level.getBlockState(middle.east(3).above(3)).isSolid(),
                    "the thickness follows the seven-cell band");
                helper.assertValueEqual(wall.knobs().getInt("height"), 10, "height is kept with the district");
                helper.assertTrue(!wall.knobs().contains("thickness"), "band thickness is not editable");
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_road_roadPatternSettings")
    public static void roadPatternSettings(GameTestHelper helper) {
        var fixture = new Fixture(helper, 1, 1, 140);
        Cleanup.on(helper, fixture::close);
        terrain(fixture, 30, x -> 0, x -> false);
        CompoundTag knobs = new CompoundTag();
        knobs.put("lamp", ItemSpec.of(ResourceLocation.withDefaultNamespace("soul_lantern")).save());
        knobs.putInt("spacing", 6);
        District road = paint(fixture, "road", Districts.polyline(
            List.of(new Cell(0, 0), new Cell(0, 29)), 5), knobs, reason -> {});
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper,
            () -> filed(fixture, road).size() == road.plan().roads().size(), "road printed"))
            .thenExecute(() -> {
                int lamps = 0;
                for (BlockPos at : BlockPos.betweenClosed(fixture.origin.offset(-5, 0, 0),
                        fixture.origin.offset(5, 6, 29))) {
                    if (fixture.level.getBlockState(at).is(Blocks.SOUL_LANTERN)) {
                        lamps++;
                    }
                }
                helper.assertTrue(lamps >= 4, "the road uses the chosen lamp and spacing: " + lamps);
                helper.assertTrue(road.knobs().contains("arch") && !road.knobs().contains("deck")
                    && !road.knobs().contains("width") && !road.knobs().contains("kerb_lights"),
                    "the bridge knobs are kept, except the mapped deck and fixed settings");
            }).thenSucceed();
    }

    private static District paint(Fixture fixture, String kind, List<Cell> points, int width) {
        return paint(fixture, kind, Districts.polyline(points, width), reason -> {});
    }

    static District paint(Fixture fixture, String kind, Set<Cell> band, Consumer<String> report) {
        return paint(fixture, kind, band, new CompoundTag(), report);
    }

    private static District paint(Fixture fixture, String kind, Set<Cell> band, CompoundTag knobs,
            Consumer<String> report) {
        UUID id = UUID.randomUUID();
        Set<Cell> absolute = band.stream().map(cell -> new Cell(fixture.origin.getX() + cell.x(),
            fixture.origin.getZ() + cell.z())).collect(java.util.stream.Collectors.toSet());
        var result = Districts.paint(fixture.level, fixture.colony, id,
            DistrictKinds.find(ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, kind)).orElseThrow(),
            knobs, 11, absolute, false, true, false, "print", false, report);
        fixture.helper.assertTrue(result.applied(), "paint " + kind + ": " + result.reason());
        return Districts.all(fixture.colony).stream().filter(district -> district.id().equals(id)).findFirst()
            .orElseThrow();
    }

    private static Set<BlockPos> filed(Fixture fixture, District district) {
        return Districts.all(fixture.colony).stream().filter(current -> current.id().equals(district.id()))
            .flatMap(current -> current.filed().values().stream()).flatMap(filing -> filing.street().stream())
            .collect(java.util.stream.Collectors.toSet());
    }

    /** Where the road is stood on along its middle row, by z. */
    private static Map<Integer, BlockPos> centre(Fixture fixture, District district) {
        Map<Integer, BlockPos> line = new HashMap<>();
        for (BlockPos at : filed(fixture, district)) {
            if (at.getX() == fixture.origin.getX()) {
                line.put(at.getZ(), at);
            }
        }
        return line;
    }

    static void assertWalks(Fixture fixture, Map<Integer, BlockPos> line, int from, int to) {
        BlockPos start = line.get(from);
        BlockPos end = line.get(to);
        fixture.resident.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
        Walking.INSTANCE.fit(fixture.resident);
        fixture.resident.setOnGround(true);
        var path = fixture.resident.getNavigation().createPath(end, 0);
        fixture.helper.assertTrue(path != null && path.canReach(), "a resident walks the road from " + start + " to " + end);
        for (int i = 0; i < path.getNodeCount(); i++) {
            BlockPos node = path.getNode(i).asBlockPos();
            fixture.helper.assertTrue(fixture.level.getFluidState(node).isEmpty(), "the walk stays dry at " + node);
        }
    }
}
