package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.BuildPresence;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictReach;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DistrictGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void mountedStreetPatterns(GameTestHelper helper) {
        var kind = DistrictKind.parse(ResourceLocation.fromNamespaceAndPath("folkways_core", "mounted_test"), """
            layer = "base"
            mounted_streets = {"wall": "custom:walkway", "ladder": "custom:ladder"}
            crossings = {"cliff_transition": "custom:transition"}
            """);
        helper.assertValueEqual(kind.mountedStreet("wall"), "custom:walkway", "declared wall street");
        helper.assertValueEqual(kind.mountedStreet("ladder"), "custom:ladder", "declared ladder");
        helper.assertValueEqual(kind.mountedStreet("cliff_transition"), "custom:transition", "declared transition");
        helper.assertValueEqual(kind.mountedStreet("stair"), "district_switchback_stair", "default stair");
        helper.assertValueEqual(kind.mountedStreet("ceiling"), "district_suspension_bridge", "default ceiling");
        helper.assertValueEqual(kind.mountedStreet("ceiling_transition"), "district_ceiling_transition",
            "default ceiling transition");
        helper.succeed();
    }

    private static Cell cell(BlockPos at) {
        return new Cell(at.getX(), at.getZ());
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void rightOfWayIntersections(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        Cell root = cell(helper.absolutePos(new BlockPos(3, 1, 3)));
        Cell east = root.move(net.minecraft.core.Direction.EAST);
        Cell north = root.move(net.minecraft.core.Direction.NORTH);
        Cell west = root.move(net.minecraft.core.Direction.WEST);
        var road = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_road")).orElseThrow();
        var alternate = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_alternate_road"))
            .orElseThrow();
        var barrier = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_barrier")).orElseThrow();
        var wall = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_wall")).orElseThrow();
        UUID first = UUID.randomUUID();
        try {
            helper.assertTrue(Districts.paint(level, colony, first, road, new CompoundTag(),
                1, Set.of(root, east), false, false).applied(), "first road");
            helper.assertTrue(Districts.paint(level, colony, UUID.randomUUID(), alternate, new CompoundTag(),
                2, Set.of(root, north), false, false).applied(), "distinct road kinds join");
            helper.assertValueEqual(Districts.all(colony).stream().filter(d -> d.floorCells().contains(root)).count(),
                1L, "intersection has exactly one owner");
            helper.assertTrue(!Districts.paint(level, colony, UUID.randomUUID(), barrier, new CompoundTag(),
                3, Set.of(root, west), false, false).applied(), "undeclared barrier crossing rejected");
            helper.assertTrue(Districts.paint(level, colony, UUID.randomUUID(), wall, new CompoundTag(),
                4, Set.of(root, west), false, false).applied(), "declared wall crossing");
            var intersection = Districts.all(colony).stream().filter(d -> d.id().equals(first)).findFirst()
                .orElseThrow();
            helper.assertValueEqual(intersection.plan().crossings().get(root), "folkways_core:test/gate",
                "declared gate pattern is persisted at the intersection");
            helper.assertTrue(!Districts.roads(colony, level).contains(west), "the wall is not a road");
            helper.succeed();
        } finally {
            colony.raze();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void paintLayerAndReach(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var origin = helper.absolutePos(new BlockPos(0, 1, 0)).atY(32);
        var base = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_base")).orElseThrow();
        var road = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_road")).orElseThrow();
        Set<Cell> brush = new HashSet<>();
        for (int x = -1; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                BlockPos pos = origin.offset(x, 0, z);
                level.setBlockAndUpdate(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
                if (x >= 0) {
                    brush.add(cell(pos));
                }
            }
        }
        Cell root = cell(origin.west());
        UUID id = UUID.randomUUID();
        try {
            var result = Districts.paint(level, colony, id, base, new CompoundTag(), 17, brush, false, false);
            helper.assertTrue(result.applied(), "base paint succeeds");
            var district = Districts.all(colony).getFirst();
            helper.assertTrue(!district.plan().lots().isEmpty(), "the district has lots");
            helper.assertValueEqual(District.load(Reader.of(district.save())), district, "record reloads");
            for (String field : java.util.List.of("realize", "resume", "finish", "autoDamageControl", "failed")) {
                helper.assertTrue(!district.save().contains(field), "district does not persist " + field);
            }
            helper.assertTrue(Districts.paint(level, colony, id, base, new CompoundTag(),
                17, brush, false, false).applied(), "identical paint succeeds");
            helper.assertValueEqual(Districts.all(colony).getFirst().plan(), district.plan(),
                "identical paint does not change the plan");
            Set<Cell> streets = new HashSet<>(district.plan().streets());
            streets.addAll(district.plan().connections());
            var context = new StateContext(colony, new Actor.Building(id), Scope.COLONY);
            var state = StateRegistry.STATES.snapshot(context, true).get("districts/" + id).getAsJsonObject();
            helper.assertValueEqual(state.get("cells").getAsInt(), brush.size(), "state exposes painted size");
            helper.assertTrue(base.layout().getFirst().weights().containsKey("home"), "layout declaration was parsed");
            var pattern = Pattern.inline(ResourceLocation.parse("folkways_core:test/footprint"), """
                footprint = footprint(width = (2, 3), depth = (2, 4), front = "street")
                def draw(site):
                    fail("footprint is read without drawing")
                """);
            helper.assertValueEqual(pattern.footprint().orElseThrow().depth().max(), 4, "static footprint");
            var firstLot = district.plan().lots().getFirst();
            helper.assertTrue(!Districts.mayStart(level, colony, district, firstLot, streets),
                "earlier queued streets do not establish world reachability");
            helper.assertTrue(!Districts.mayStart(level, colony, district, firstLot, Set.of()),
                "unbuilt and unqueued streets cannot admit a lot");
            helper.assertTrue(district.plan().lots().stream()
                .allMatch(lot -> streets.contains(lot.frontage())
                    && !DistrictReach.path(lot.frontage(), streets.stream().min(Cell::compareTo).orElseThrow(),
                        (from, to) -> streets.contains(to) ? 1 : -1).isEmpty()),
                "every lot connects to its district street network");
            helper.assertTrue(!Districts.paint(level, colony, UUID.randomUUID(), base, new CompoundTag(),
                19, brush, false, false).applied(), "overlapping base rejected");
            Cell cut = district.plan().lots().getFirst().entry();
            BlockPos placed = new BlockPos(cut.x(), origin.getY(), cut.z());
            level.setBlockAndUpdate(placed, Blocks.BRICKS.defaultBlockState());
            UUID roadId = UUID.randomUUID();
            var refused = Districts.paint(level, colony, roadId, road, new CompoundTag(), 0,
                Set.of(cut), false, false);
            helper.assertValueEqual(refused.conflicts(), java.util.List.of(cut), "occupied cell conflict");
            helper.assertTrue(!refused.applied(), "confirmation required");
            helper.assertTrue(Districts.paint(level, colony, roadId, road, new CompoundTag(), 0,
                Set.of(cut), false, true).applied(), "confirmed overlay applied");
            helper.assertTrue(level.getBlockState(placed).is(Blocks.BRICKS), "painting does not demolish");
            helper.assertTrue(Districts.all(colony).stream().filter(record -> record.id().equals(id))
                .noneMatch(record -> record.floorCells().contains(cut)), "base cell removed");
            level.setBlockAndUpdate(placed, Blocks.AIR.defaultBlockState());
            helper.succeed();
        } finally {
            for (int x = -1; x < 9; x++) {
                for (int z = 0; z < 9; z++) {
                    BlockPos pos = origin.offset(x, 0, z);
                    level.setBlockAndUpdate(pos.below(), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                }
            }
            colony.raze();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void overlapBlockedOrOverride(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var origin = helper.absolutePos(new BlockPos(0, 1, 0)).atY(40);
        var base = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_base")).orElseThrow();
        var road = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_road")).orElseThrow();
        try {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 9; z++) {
                    BlockPos pos = origin.offset(x, 0, z);
                    level.setBlockAndUpdate(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState());
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
                }
            }
            UUID first = UUID.randomUUID();
            helper.assertTrue(paint(level, colony, first, base, area(origin, 0, 9), Districts.Overlap.BLOCKED)
                .applied(), "the first base district");
            // Blocked: what reaches into the first stops at its edge, and what lies wholly in it is refused.
            UUID second = UUID.randomUUID();
            helper.assertTrue(paint(level, colony, second, base, area(origin, 6, 16), Districts.Overlap.BLOCKED)
                .applied(), "a blocked paint keeps what lies outside");
            helper.assertTrue(cells(colony, first).containsAll(area(origin, 0, 9)), "the first keeps its ground");
            helper.assertValueEqual(cells(colony, second), area(origin, 9, 16), "the second stops at the first");
            var refused = paint(level, colony, UUID.randomUUID(), base, area(origin, 2, 5),
                Districts.Overlap.BLOCKED);
            helper.assertTrue(!refused.applied(), "a paint wholly on other districts is refused");
            helper.assertValueEqual(refused.reason(), "blocked_by_districts", "refused as held by districts");
            // Override: the second paints back over part of the first, which gives that ground up.
            helper.assertTrue(paint(level, colony, second, base, area(origin, 6, 9), Districts.Overlap.OVERRIDE)
                .applied(), "an overriding paint");
            helper.assertValueEqual(cells(colony, first), area(origin, 0, 6), "the first gave its ground up");
            helper.assertValueEqual(cells(colony, second), area(origin, 6, 16), "the second took it");
            // Rights of way obey the same ownership rules as other districts.
            var district = Districts.all(colony).stream().filter(record -> record.id().equals(first))
                .findFirst().orElseThrow();
            Cell cut = district.plan().lots().getFirst().entry();
            UUID roadId = UUID.randomUUID();
            helper.assertTrue(!paint(level, colony, roadId, road, Set.of(cut), Districts.Overlap.BLOCKED)
                .applied(), "a road stops at a base district in blocked mode");
            helper.assertTrue(paint(level, colony, roadId, road, Set.of(cut), Districts.Overlap.OVERRIDE)
                .applied(), "a road can take the ground in override mode");
            helper.assertTrue(!cells(colony, first).contains(cut), "the road took the base cell");
            helper.assertTrue(cells(colony, roadId).contains(cut), "the road holds the cell");
            helper.assertTrue(paint(level, colony, first, base, Set.of(cut), Districts.Overlap.OVERRIDE)
                .applied(), "base override can take a road cell back");
            helper.succeed();
        } finally {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 9; z++) {
                    BlockPos pos = origin.offset(x, 0, z);
                    level.setBlockAndUpdate(pos.below(), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                }
            }
            colony.raze();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void creativePrintCompletesLots(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var origin = helper.absolutePos(new BlockPos(0, 1, 0)).atY(48);
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_print_base")).orElseThrow();
        UUID id = UUID.randomUUID();
        for (Cell cell : area(origin, 0, 9)) {
            level.setBlockAndUpdate(new BlockPos(cell.x(), origin.getY() - 1, cell.z()),
                Blocks.GRASS_BLOCK.defaultBlockState());
        }
        var failures = new java.util.ArrayList<String>();
        var result = Districts.paint(level, colony, id, kind, new CompoundTag(), 17, area(origin, 0, 9),
            false, true, false, "print", false, failures::add);
        helper.assertTrue(result.applied(), "creative paint succeeds");
        var district = Districts.all(colony).getFirst();
        long lots = district.plan().lots().stream().filter(lot -> !lot.role().isEmpty()).count();
        helper.assertTrue(lots > 0, "the district has planned houses");
        BuildPresence.pauseDistrict(colony, id, true);
        helper.startSequence().thenIdle(30).thenExecute(() -> {
            helper.assertTrue(Buildings.all(colony).isEmpty(), "paused district registers no buildings");
            for (Cell cell : area(origin, 0, 9)) {
                BlockPos at = new BlockPos(cell.x(), origin.getY(), cell.z());
                helper.assertTrue(level.getBlockState(at.below()).is(Blocks.GRASS_BLOCK), "no streets printed");
                helper.assertTrue(level.getBlockState(at).isAir(), "no houses printed");
            }
            BuildPresence.pauseDistrict(colony, id, false);
        }).thenWaitUntil(AsyncWait.until(helper,
            () -> !DistrictGrowth.generating(colony, id), "creative district printing")).thenExecute(() -> {
                try {
                    helper.assertTrue(failures.isEmpty(), "printing failures: " + failures);
                    var houses = Buildings.all(colony).stream()
                        .filter(building -> building.settings().getString("district:role").equals("home")).toList();
                    helper.assertValueEqual((long) houses.size(), lots, "every planned house is registered");
                    helper.assertTrue(houses.stream().allMatch(building -> building.cells().stream()
                        .anyMatch(at -> level.getBlockState(at).is(Blocks.BRICKS))), "all houses stand in the world");
                    helper.assertTrue(Buildings.all(colony).stream()
                        .anyMatch(building -> building.settings().getString("district:role").equals("street")),
                        "streets are printed too");
                } finally {
                    for (Cell cell : area(origin, 0, 9)) {
                        for (int y = -1; y < 3; y++) {
                            level.setBlockAndUpdate(new BlockPos(cell.x(), origin.getY() + y, cell.z()),
                                Blocks.AIR.defaultBlockState());
                        }
                    }
                    colony.raze();
                }
            }).thenSucceed();
    }

    private static Districts.Paint paint(net.minecraft.server.level.ServerLevel level,
            io.github.izakyl.folkways.core.colony.api.Colony colony, UUID id, DistrictKind kind, Set<Cell> brush,
            Districts.Overlap overlap) {
        return Districts.paint(level, colony, id, kind, new CompoundTag(), id.getMostSignificantBits(), brush, false,
            true, false, "", true, overlap, reason -> { });
    }

    /** The columns from {@code fromX} up to, not including, {@code toX}, nine deep. */
    private static Set<Cell> area(BlockPos origin, int fromX, int toX) {
        Set<Cell> cells = new HashSet<>();
        for (int x = fromX; x < toX; x++) {
            for (int z = 0; z < 9; z++) {
                cells.add(cell(origin.offset(x, 0, z)));
            }
        }
        return cells;
    }

    private static Set<Cell> cells(io.github.izakyl.folkways.core.colony.api.Colony colony, UUID id) {
        return Districts.all(colony).stream().filter(record -> record.id().equals(id)).findFirst()
            .map(District::floorCells).orElse(Set.of());
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void caveSurface(GameTestHelper helper) {
        planSurface(helper, true);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void bowlSurface(GameTestHelper helper) {
        planSurface(helper, false);
    }

    private static void planSurface(GameTestHelper helper, boolean roof) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        BlockPos origin = helper.absolutePos(new BlockPos(0, 1, 0)).atY(32);
        Set<SurfaceCell> surfaces = new HashSet<>();
        try {
            for (int x = 0; x < 9; x++) {
                for (int z = 0; z < 9; z++) {
                    BlockPos floor = origin.offset(x, -1, z);
                    level.setBlockAndUpdate(floor, Blocks.GRASS_BLOCK.defaultBlockState());
                    surfaces.add(new SurfaceCell(floor, Direction.UP));
                    if (roof) {
                        level.setBlockAndUpdate(floor.above(9), Blocks.STONE.defaultBlockState());
                    } else if (x == 0 || z == 0 || x == 8 || z == 8) {
                        level.setBlockAndUpdate(floor.above(), Blocks.STONE.defaultBlockState());
                        surfaces.remove(new SurfaceCell(floor, Direction.UP));
                        surfaces.add(new SurfaceCell(floor.above(), Direction.UP));
                    }
                }
            }
            var kind = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_base")).orElseThrow();
            Cell root = cell(origin.offset(4, 0, 4));
            var result = Districts.paintSurfaces(level, colony, UUID.randomUUID(), kind, new CompoundTag(), 17,
                surfaces, false, false, false, "");
            helper.assertTrue(result.applied(), "paint succeeds: " + result.reason());
            District district = Districts.all(colony).getFirst();
            helper.assertTrue(!district.plan().lots().isEmpty(), "surface has lots");
            helper.assertTrue(district.plan().lots().stream().flatMap(lot -> lot.rect().cells())
                .anyMatch(at -> Districts.stance(level, district.cells(), at).getY() == origin.getY()),
                "lots use the bottom, not the roof or rim");
            helper.assertValueEqual(district.cells(), surfaces, "painted faces survive persistence");
            helper.succeed();
        } finally {
            for (int x = 0; x < 9; x++) {
                for (int z = 0; z < 9; z++) {
                    BlockPos floor = origin.offset(x, -1, z);
                    level.setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(floor.above(), Blocks.AIR.defaultBlockState());
                    if (roof) {
                        level.setBlockAndUpdate(floor.above(9), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            colony.raze();
        }
    }
}
