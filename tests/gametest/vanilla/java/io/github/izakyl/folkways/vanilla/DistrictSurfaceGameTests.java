package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.BlueprintBuildOrder;
import io.github.izakyl.folkways.core.build.BuildContent;
import io.github.izakyl.folkways.core.build.BuildRefusal;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictReach;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.SurfaceAtlas;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.build.district.SurfaceRoads;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.DraftRefusal;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.colony.internal.ColonyMemberWrites;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.travel.internal.Faring;
import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictSurfaceGameTests {

    private static final Set<String> LEISURE = Set.of("strolling", "relaxing");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictSurfaceGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void sphereAtlas(GameTestHelper helper) {
        sphere(helper, false);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 20000)
    public static void spherePrint(GameTestHelper helper) {
        sphere(helper, true);
    }

    private static void sphere(GameTestHelper helper, boolean print) {
        var level = helper.getLevel();
        BlockPos centre = helper.absolutePos(new BlockPos(16, 1, 16)).atY(print ? 230 : 160);
        int radius = 24;
        Set<BlockPos> shell = new HashSet<>();
        Set<SurfaceCell> painted = new HashSet<>();
        var colony = Colonies.mint(level.getServer());
        if (print) {
            Cleanup.on(helper, () -> {
                Buildings.all(colony).forEach(building -> building.cells().forEach(at ->
                    level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState())));
                colony.raze();
                shell.forEach(at -> level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
            });
        }
        try {
            for (int x = -radius - 1; x <= radius + 1; x++) {
                for (int y = -radius - 1; y <= radius + 1; y++) {
                    for (int z = -radius - 1; z <= radius + 1; z++) {
                        int distance = x * x + y * y + z * z;
                        if (distance >= radius * radius && distance < (radius + 2) * (radius + 2)) {
                            BlockPos at = centre.offset(x, y, z);
                            level.getChunkAt(at);
                            level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                            shell.add(at);
                            for (Direction direction : Direction.values()) {
                                int a = x + direction.getStepX();
                                int b = y + direction.getStepY();
                                int c = z + direction.getStepZ();
                                if (a * a + b * b + c * c < radius * radius) {
                                    painted.add(new SurfaceCell(at, direction));
                                }
                            }
                        }
                    }
                }
            }
            var atlas = SurfaceAtlas.build(level, painted);
            helper.assertValueEqual(atlas.charts().stream().map(SurfaceAtlas.Chart::normal)
                .collect(java.util.stream.Collectors.toSet()), Set.of(Direction.values()), "six orientations");
            helper.assertTrue(atlas.excluded().size() < painted.size(), "sphere has usable surface");
            var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:residential")).orElseThrow();
            var result = Districts.paintSurfaces(level, colony, UUID.randomUUID(), kind, new CompoundTag(), 9,
                painted, false, false, false, print ? "print" : "");
            helper.assertTrue(result.applied(), "paint sphere: " + result.reason());
            var district = Districts.all(colony).getFirst();
            helper.assertValueEqual(district.atlas().excluded(), atlas.excluded(), "excluded faces survive persistence");
            helper.assertValueEqual(district.atlas().seams(), atlas.seams(), "chart seams survive persistence");
            helper.assertTrue(!atlas.seams().isEmpty(), "adjacent chart faces have seams");
            var lots = district.plan().lots();
            helper.assertTrue(!lots.isEmpty(), "sphere has lots; excluded=" + atlas.excluded().size() + ", charts="
                + atlas.charts().stream().map(chart -> chart.normal() + ":" + chart.cells().size()).toList());
            for (int i = 0; i < lots.size(); i++) {
                var lot = lots.get(i);
                helper.assertTrue(district.atlas().roads().reaches(SurfaceRoads.frontage(level, painted, lot), at -> true),
                    "planned frontage connects to the district network");
                helper.assertTrue(lots.get(i).anchors().stream().noneMatch(atlas.excluded()::contains),
                    "lot excludes curvature");
                for (int j = 0; j < i; j++) {
                    helper.assertTrue(!lots.get(i).box().intersects(lots.get(j).box()), "lot boxes do not intersect");
                }
            }
            if (print) {
                helper.assertTrue(lots.stream().anyMatch(lot -> lot.normal() == Direction.UP && !lot.role().isEmpty()),
                    "sphere has a floor building");
                helper.assertTrue(lots.stream().anyMatch(lot -> lot.normal() == Direction.DOWN && !lot.role().isEmpty()),
                    "sphere has a hanging building");
                helper.assertTrue(lots.stream().anyMatch(lot -> lot.normal().getAxis().isHorizontal()
                    && !lot.role().isEmpty()), "sphere has a cliff building");
                BlockPos root = district.atlas().roads().streets().entrySet().stream()
                    .filter(entry -> entry.getKey().equals(entry.getValue().parent()) && entry.getValue().pattern().isEmpty())
                    .map(Map.Entry::getKey).findFirst().orElseThrow();
                var resident = PersonBody.RESIDENT.get().create(level);
                resident.setNoAi(true);
                resident.moveTo(root.getX() + 0.5, root.getY(), root.getZ() + 0.5);
                level.addFreshEntity(resident);
                colony.hold(PersonContent.ID, Claimed.Entity.of(resident)).orElseThrow();
                resident.joinColony(colony.id());
                colony.entered(resident);
                Cleanup.on(helper, resident::discard);
                long expected = lots.stream().filter(lot -> !lot.role().isEmpty()).count();
                helper.assertTrue(expected > 0, "sphere has assigned buildings");
                helper.startSequence().thenWaitUntil(() -> {
                    ColonyWays.advance(ColonyData.find(level.getServer(), colony.id()).orElseThrow(), level);
                    helper.assertTrue(!DistrictGrowth.generating(colony, district.id()),
                        "waiting for sphere printing to finish");
                }).thenWaitUntil(AsyncWait.until(helper, () -> {
                    ColonyWays.advance(ColonyData.find(level.getServer(), colony.id()).orElseThrow(), level);
                    return lots.stream().filter(lot -> !lot.role().isEmpty()).allMatch(lot ->
                        DistrictReach.walkable(level, colony, SurfaceRoads.frontage(level, painted, lot)));
                }, "all sphere frontages are reachable")).thenExecute(() -> {
                    Set<BlockPos> reached = district.atlas().roads().reachable(level);
                    helper.assertTrue(lots.stream().allMatch(lot ->
                        reached.contains(SurfaceRoads.frontage(level, painted, lot))),
                        "all printed roads still connect after building houses");
                    helper.assertValueEqual(Buildings.all(colony).stream().filter(building ->
                        !Set.of("street", "surface_street", "terrace").contains(
                            building.settings().getString("district:role"))).count(), expected,
                        "all buildings printed; remaining=" + lots.stream().filter(lot -> !lot.role().isEmpty())
                            .filter(lot -> !DistrictGrowth.lotState(level, colony, district, lot).equals("built"))
                            .map(lot -> lot.normal() + ":" + lot.rect() + ":"
                                + DistrictGrowth.lotState(level, colony, district, lot)).toList());
                }).thenSucceed();
            } else {
                helper.succeed();
            }
        } finally {
            if (!print) {
                colony.raze();
                shell.forEach(at -> level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
            }
        }
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void isolatedWallCottagePrints(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        BlockPos origin = helper.absolutePos(new BlockPos(5, 1, 5)).atY(120);
        Set<SurfaceCell> painted = new HashSet<>();
        for (int x = 0; x < 18; x++) {
            for (int y = 0; y < 18; y++) {
                BlockPos at = origin.offset(x, y, 0);
                level.getChunkAt(at);
                level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                painted.add(new SurfaceCell(at, Direction.SOUTH));
            }
        }
        Cleanup.on(helper, () -> {
            Buildings.all(colony).forEach(building -> building.cells().forEach(at ->
                level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState())));
            painted.forEach(cell -> level.setBlockAndUpdate(cell.block(), Blocks.AIR.defaultBlockState()));
            colony.raze();
        });
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:residential")).orElseThrow();
        UUID id = UUID.randomUUID();
        var result = Districts.paintSurfaces(level, colony, id, kind, new CompoundTag(), 9, painted,
            false, false, false, "print");
        helper.assertTrue(result.applied(), "isolated wall painted");
        var district = Districts.all(colony).getFirst();
        helper.assertTrue(district.plan().lots().stream().anyMatch(lot -> !lot.role().isEmpty()),
            "wall-only paint has mounted lots");
        helper.assertTrue(district.atlas().roads().streets().entrySet().stream()
            .filter(entry -> entry.getKey().equals(entry.getValue().parent()))
            .allMatch(entry -> !entry.getValue().pattern().isEmpty()), "floating street roots require construction");
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> !DistrictGrowth.generating(colony, id),
            "isolated wall printing finished")).thenExecute(() -> {
                helper.assertTrue(Buildings.all(colony).stream().anyMatch(building ->
                    building.source().contains("mounted_cottage")), "wall cottage printed");
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void wallCottagePrints(GameTestHelper helper) {
        printCottage(helper, Direction.SOUTH, false, false);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void ceilingCottagePrints(GameTestHelper helper) {
        printCottage(helper, Direction.DOWN, false, false);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void interruptedCliffRoad(GameTestHelper helper) {
        printCottage(helper, Direction.SOUTH, true, false);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 60000,
        batch = "district_survival_cliff")
    public static void survivalCliffRoad(GameTestHelper helper) {
        printCottage(helper, Direction.SOUTH, false, true);
    }

    private static void clearCliffFixture(ServerLevel level, BlockPos origin) {
        for (BlockPos at : BlockPos.betweenClosed(origin.offset(-2, -25, -2), origin.offset(18, 25, 18))) {
            if (!level.getBlockState(at).isAir()) {
                level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static void printCottage(GameTestHelper helper, Direction direction, boolean cut, boolean survival) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(5, 1, 5)).atY(80);
        if (survival) {
            // The high-altitude fixture is outside the structure that the GameTest runner clears.
            // Unfinished orders can leave blocks behind even when the colony and completed buildings are removed.
            clearCliffFixture(level, origin);
        }
        Set<SurfaceCell> painted = new HashSet<>();
        var colony = Colonies.mint(level.getServer());
        Runnable clear = () -> {
            colony.raze();
            painted.forEach(cell -> level.setBlockAndUpdate(cell.block(), Blocks.AIR.defaultBlockState()));
            if (survival) {
                clearCliffFixture(level, origin);
            }
        };
        Runnable[] cleanup = {clear};
        Cleanup.on(helper, () -> cleanup[0].run());
        for (int x = 0; x < 15; x++) {
            for (int z = 0; z < 15; z++) {
                BlockPos at = direction == Direction.DOWN ? origin.offset(x, 0, z) : origin.offset(x, z, 0);
                level.getChunkAt(at);
                level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                painted.add(new SurfaceCell(at, direction));
            }
        }
        // A wall and a usable floor tie the overhead district to the colony, rather than printing an isolated roof.
        int bottom = direction == Direction.DOWN ? -15 : -1;
        for (int x = 0; x < 15; x++) {
            for (int d = 1; d <= 8; d++) {
                BlockPos at = origin.offset(x, bottom, d);
                level.setBlockAndUpdate(at, survival ? Blocks.STONE_BRICKS.defaultBlockState()
                    : Blocks.STONE.defaultBlockState());
                painted.add(new SurfaceCell(at, Direction.UP));
            }
            if (direction == Direction.DOWN) {
                for (int y = bottom + 1; y < 0; y++) {
                    BlockPos at = origin.offset(x, y, -1);
                    level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                    painted.add(new SurfaceCell(at, Direction.SOUTH));
                }
            }
        }
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:residential")).orElseThrow();
        UUID id = UUID.randomUUID();
        var result = Districts.paintSurfaces(level, colony, id, kind, new CompoundTag(), 9, painted,
            false, false, false, survival ? "build" : "print");
        helper.assertTrue(result.applied(), "paint mounted district: " + result.reason());
        var district = Districts.all(colony).getFirst();
        var naturalStreet = district.atlas().roads().streets().entrySet().stream()
            .filter(entry -> entry.getKey().equals(entry.getValue().parent()) && entry.getValue().pattern().isEmpty())
            .map(Map.Entry::getKey).findFirst();
        helper.assertTrue(naturalStreet.isPresent(),
            "mounted lots leave a natural street connection clear: " + district.atlas().roads());
        var lots = district.plan().lots().stream().filter(lot -> lot.normal() == direction && !lot.role().isEmpty())
            .toList();
        helper.assertTrue(!lots.isEmpty(), "mounted lots have house roles");
        helper.assertTrue(lots.stream().noneMatch(lot -> Districts.mayStart(level, colony, district, lot, Set.of())),
            "survival construction waits for later street network");
        BlockPos start = naturalStreet.orElseThrow();
        var resident = PersonBody.RESIDENT.get().create(level);
        cleanup[0] = () -> {
            resident.discard();
            clear.run();
        };
        resident.setNoAi(true);
        resident.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
        if (survival) {
            // Keep enough materials with the resident to exercise construction access without stock resupply.
            for (int slot = 0; slot < 5; slot++) {
                resident.pack().setItem(slot, new ItemStack(Items.OAK_PLANKS, 64));
            }
            for (int slot = 5; slot < 7; slot++) {
                resident.pack().setItem(slot, new ItemStack(Items.SPRUCE_PLANKS, 64));
            }
            resident.pack().setItem(7, new ItemStack(Items.OAK_LOG, 64));
            resident.pack().setItem(8, new ItemStack(Items.SCAFFOLDING, 64));
            resident.pack().setItem(9, new ItemStack(Items.IRON_AXE));
            resident.pack().setItem(10, new ItemStack(Items.IRON_PICKAXE));
            resident.pack().setItem(11, new ItemStack(Items.BREAD, 64));
            resident.pack().setItem(12, new ItemStack(Items.IRON_SHOVEL));
            // Leave room for scaffold recovery and blocks removed by construction; this fixture has no store.
            resident.pack().setItem(14, new ItemStack(Items.SHEARS));
            resident.pack().setItem(16, new ItemStack(Items.OAK_PLANKS, 64));
            resident.pack().setItem(17, new ItemStack(Items.STONE_BRICKS, 64));
        }
        level.addFreshEntity(resident);
        colony.hold(PersonContent.ID, Claimed.Entity.of(resident)).orElseThrow();
        resident.joinColony(colony.id());
        colony.entered(resident);
        LaborFixture labor = survival ? new LaborFixture(colony, level) : null;
        boolean[] closed = {false};
        boolean[] ready = {!survival};
        Set<UUID> constructionTargets = new HashSet<>();
        Map<UUID, Set<UUID>> dependencies = new HashMap<>();
        cleanup[0] = () -> {
            closed[0] = true;
            if (labor != null) {
                labor.close();
            }
            resident.discard();
            Buildings.all(colony).forEach(building -> building.cells().forEach(at ->
                level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState())));
            clear.run();
        };
        helper.onEachTick(() -> {
            if (closed[0]) {
                return;
            }
            if (labor != null && ready[0]) {
                helper.assertTrue(resident.isAlive(), "resident survived cliff construction at " + resident.position());
                var previousRoute = labor.route(resident);
                labor.tick();
                // Leisure walks between jobs may fail to find a way; only construction work is held to reachability.
                helper.assertTrue(resident.balk().stream()
                    .filter(balk -> !LEISURE.contains(balk.doing().what().getPath()))
                    .noneMatch(balk -> balk.why() == LaborRefusal.NO_WAY_THERE
                        || balk.why() == BuildRefusal.NO_WAY_TO_BUILD),
                    "resident never abandons an unreachable construction target: " + resident.balk()
                        + " at " + resident.blockPosition() + "; route=" + previousRoute.stream()
                            .map(node -> node.spec().site() + ": " + node.spec().stances()).toList());
                helper.assertTrue(labor.diagnosis().refused().stream().noneMatch(refusal ->
                    refusal.why() == LaborRefusal.NO_WAY_THERE || refusal.why() == BuildRefusal.NO_WAY_TO_BUILD),
                    "no failed construction approach: " + labor.diagnosis());
                var route = labor.route(resident);
                if (!route.isEmpty() && route.getFirst().spec().owner().equals(BuildContent.ID)) {
                    constructionTargets.add(route.getFirst().spec().id());
                }
                Set<UUID> finished = Buildings.all(colony).stream().map(building -> building.id())
                    .collect(java.util.stream.Collectors.toSet());
                for (UUID order : finished) {
                    helper.assertTrue(finished.containsAll(dependencies.getOrDefault(order, Set.of())),
                        "a district order finishes only after its predecessors");
                }
            } else {
                ColonyWays.advance(ColonyData.find(level.getServer(), colony.id()).orElseThrow(), level);
            }
        });
        BooleanSupplier cottagesBuilt = () -> Buildings.all(colony).stream()
            .filter(building -> building.source().contains("mounted_cottage"))
            .filter(building -> lots.stream().anyMatch(lot -> building.cells().stream()
                .anyMatch(lot.box()::isInside))).count() >= (survival ? lots.size() : 1);
        // Survival construction is simulated labor, not just an asynchronous drawing. Its existing
        // tick budget measures how much the resident can actually do regardless of server throughput.
        Runnable awaitCottages = survival
            ? () -> helper.assertTrue(cottagesBuilt.getAsBoolean(),
                "all cliff cottages built by resident: " + labor.diagnosis())
            : AsyncWait.until(helper, cottagesBuilt, "mounted cottage printed");
        var sequence = helper.startSequence();
        if (survival) {
            // The drawing workers publish their orders asynchronously. Idle labor must not send the
            // resident on a random leisure walk before the initial street network is planned.
            sequence.thenWaitUntil(AsyncWait.until(helper, () -> {
                District current = Districts.all(colony).getFirst();
                return networkFiled(current)
                    && current.filed().values().stream().filter(filing -> filing.street().isEmpty()).count()
                        == lots.size()
                    && DistrictReach.walkable(level, colony, start);
            }, "cliff orders and initial street reachable")).thenExecute(() -> {
                District current = Districts.all(colony).getFirst();
                var orders = Reader.of(colony.kept(BuildContent.ID).getCompound("book")).children("buildOrders")
                    .stream().map(entry -> BlueprintBuildOrder.load(entry, level.registryAccess()).orElseThrow())
                    .toList();
                helper.assertTrue(Buildings.all(colony).isEmpty(), "all lots are ordered before any road finishes");
                helper.assertTrue(networkFiled(current), "all mounted streets have orders before construction");
                orders.forEach(order -> dependencies.put(order.id(), order.after()));
                helper.assertTrue(dependencies.values().stream().anyMatch(after -> !after.isEmpty()),
                    "the filed orders include street dependencies");
                resident.setNoAi(false);
                ready[0] = true;
            });
        }
        sequence.thenWaitUntil(awaitCottages)
            .thenExecute(() -> {
                helper.assertTrue(!survival || !constructionTargets.isEmpty(), "resident performed construction work");
                helper.assertTrue(!survival || !dependencies.isEmpty(), "district orders were filed as one plan");
                helper.assertTrue(lots.stream().anyMatch(lot -> {
                    var box = lot.box();
                    for (int x = box.minX() + 1; x < box.maxX(); x++) {
                        for (int z = box.minZ() + 1; z < box.maxZ(); z++) {
                            if (!level.getBlockState(new BlockPos(x, box.minY(), z)).is(Blocks.OAK_PLANKS)
                                    || !level.getBlockState(new BlockPos(x, box.minY() + 1, z)).isAir()) {
                                return false;
                            }
                        }
                    }
                    return true;
                }), "printed cottage has a horizontal floor");
            });
        if (cut) {
            var lot = lots.getFirst();
            BlockPos frontage = SurfaceRoads.frontage(lot);
            Map<BlockPos, BlockState> cutBlocks = new HashMap<>();
            sequence.thenWaitUntil(AsyncWait.until(helper, () ->
                !DistrictGrowth.generating(colony, district.id()), "all printing finished"))
                .thenWaitUntil(AsyncWait.until(helper, () -> Districts.mayStart(level, colony, district, lot,
                    Set.of()), "frontage reachable before road cut")).thenExecute(() -> {
                    var network = district.atlas().roads();
                    BlockPos broken = network.streets().keySet().stream().filter(at -> !at.equals(start)
                        && !at.equals(frontage) && !network.streets().get(at).pattern().isEmpty())
                        .filter(at -> !network.reaches(frontage, cell -> !cell.equals(at))).findFirst().orElseThrow();

                    // Open a gap across the road, not just a single cell that can be bypassed or jumped.
                    for (BlockPos step : network.streets().keySet()) {
                        if (step.equals(start) || step.equals(frontage) || network.streets().get(step).pattern().isEmpty()) {
                            continue;
                        }
                        for (BlockPos at : Set.of(step, step.below())) {
                            if (at.equals(frontage) || at.equals(frontage.below())) {
                                continue;
                            }
                            cutBlocks.putIfAbsent(at, level.getBlockState(at));
                            ChangeCauses.environmental(level, at);
                            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                        }
                    }
                    ColonyMemberWrites.reconcile(level.getServer());
                    helper.assertTrue(cutBlocks.containsKey(broken), "planned road was interrupted");
                    helper.assertTrue(Footing.withFeetAt(level, frontage), "the lot frontage itself remains standable");
                    // Re-read the world rather than relying on cached paths observed before the destruction.
                    ColonyWays.forget(colony.id(), level.dimension());
                    ColonyWays.advance(ColonyData.find(level.getServer(), colony.id()).orElseThrow(), level);
                }).thenWaitUntil(AsyncWait.until(helper, () ->
                    ColonyWays.published(colony.id(), level).map(graph ->
                        graph.anyoneReaches(Set.of(WorldPos.of(level, frontage))) instanceof Faring.No).orElse(false)
                        && !Districts.mayStart(level, colony, district, lot, Set.of()),
                    "disconnected lot cannot start")).thenExecute(() -> {
                    cutBlocks.forEach(level::setBlockAndUpdate);
                    ColonyMemberWrites.reconcile(level.getServer());
                }).thenWaitUntil(AsyncWait.until(helper, () -> Districts.mayStart(level, colony, district, lot,
                    Set.of()), "repaired frontage reachable"));
        }
        sequence.thenSucceed();
    }

    private static boolean networkFiled(District district) {
        return district.atlas().roads().streets().entrySet().stream()
            .filter(entry -> !entry.getValue().pattern().isEmpty())
            .allMatch(entry -> district.filed().containsKey("road:" + entry.getKey().asLong()));
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1000)
    public static void floatingPartRejected(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 1, 2)).atY(100);
        BlockPos anchor = origin.north();
        level.setBlockAndUpdate(anchor, Blocks.STONE.defaultBlockState());
        var pattern = Pattern.inline(ResourceLocation.parse("folkways_vanilla:test/floating_mount"), """
            mounts = ["wall"]
            def draw(site):
                return [part("attached", site.zone, ["minecraft:stone"]),
                        part("floating", site.zone.at(y = 3), ["minecraft:stone"])]
            """);
        var hint = new Hint.Zone(origin, origin);
        var commission = new Commission(hint, Chosen.defaults(pattern.knobs()), pattern.capture(level, hint),
            Direction.NORTH, 0, Direction.SOUTH, Set.of(new SurfaceCell(anchor, Direction.SOUTH)));
        var result = pattern.drawOn(commission);
        helper.assertTrue(result instanceof Drawn.Refused refused && refused.why() == DraftRefusal.UNSUPPORTED_MOUNT,
            "floating structure rejected: " + result);
        level.setBlockAndUpdate(anchor, Blocks.AIR.defaultBlockState());
        helper.succeed();
    }
}
