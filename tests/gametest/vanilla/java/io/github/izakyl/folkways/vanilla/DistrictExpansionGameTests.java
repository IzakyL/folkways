package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.Building;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictReach;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.build.district.SurfaceRoads;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictExpansionGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictExpansionGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void expandExistingResidential(GameTestHelper helper) {
        expand(helper, true);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void adjoiningResidential(GameTestHelper helper) {
        expand(helper, false);
    }

    private static void expand(GameTestHelper helper, boolean same) {
        // The fixtures extend beyond their GameTest structures; keep their printed houses apart.
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 54, 34, same ? 64 : 32);
        Cleanup.on(helper, fixture::close);
        fixture.road(54, true);
        UUID id = UUID.randomUUID();
        var initial = fixture.paint(id, "residential", fixture.rect(0, 1, 34, 17), new CompoundTag(), "print");
        helper.assertTrue(!initial.plan().lots().isEmpty(), "original district has lots");
        List<Building> built = new ArrayList<>();
        UUID next = same ? id : UUID.randomUUID();
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, id);
        }, "original district printed")).thenExecute(() -> {
            built.addAll(Buildings.all(fixture.colony));
            helper.assertTrue(initial.plan().lots().stream().filter(lot -> !lot.role().isEmpty()).allMatch(lot ->
                DistrictGrowth.lotState(fixture.level, fixture.colony, initial, lot).equals("built")),
                "original assigned lots have buildings: " + initial.plan().lots().stream()
                    .filter(lot -> !lot.role().isEmpty()).map(lot -> DistrictGrowth.lotState(fixture.level, fixture.colony, initial, lot)).toList());
            helper.assertTrue(built.stream().anyMatch(building ->
                !Set.of("street", "surface_street").contains(building.settings().getString("district:role"))),
                "recorded original buildings");
            fixture.paint(next, "residential", fixture.rect(34, 1, 20, 17), new CompoundTag(), "print");
            helper.assertTrue(current(fixture, id).plan().lots().containsAll(initial.plan().lots()),
                "painting keeps every original lot, including its role and anchors");
        }).thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, next);
        }, "extension printed")).thenExecute(() -> {
            // A failed earlier assertion may already have released the fixture.
            if (helper.testInfo.hasFailed()) {
                return;
            }
            var original = current(fixture, id);
            helper.assertTrue(original.plan().lots().containsAll(initial.plan().lots()), "original lots are unchanged");
            helper.assertTrue(current(fixture, next).plan().lots().stream()
                .anyMatch(lot -> !initial.plan().lots().contains(lot) && !lot.role().isEmpty()),
                "extension supplies a new assigned lot");
            for (var building : built) {
                var retained = Buildings.all(fixture.colony).stream()
                    .filter(candidate -> candidate.id().equals(building.id())).findFirst().orElseThrow();
                helper.assertValueEqual(retained.anchor(), building.anchor(), "original building anchor");
                helper.assertValueEqual(retained.cells(), building.cells(), "original building cells");
                helper.assertValueEqual(retained.builtAt(), building.builtAt(), "original building was not rebuilt");
            }
            helper.assertTrue(initial.plan().lots().stream().filter(lot -> !lot.role().isEmpty()).allMatch(lot ->
                DistrictGrowth.lotState(fixture.level, fixture.colony, original, lot).equals("built")),
                "original buildings still occupy their lots");
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void expandingFilesOnlyNewLots(GameTestHelper helper) {
        // Earlier expansion tests print houses on the shared platform at y=32.
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 54, 34, 96);
        Cleanup.on(helper, fixture::close);
        fixture.road(54, true);
        UUID id = UUID.randomUUID();
        fixture.paint(id, "residential", fixture.rect(0, 1, 34, 17), new CompoundTag(), "print");
        Map<String, District.Filing> previous = new HashMap<>();
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, id);
        }, "original district printed")).thenExecute(() -> {
            previous.putAll(current(fixture, id).filed());
            helper.assertTrue(!previous.isEmpty(), "district remembers its original orders");
            fixture.paint(id, "residential", fixture.rect(34, 1, 20, 17), new CompoundTag(), "build");
        }).thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return current(fixture, id).filed().size() > previous.size();
        }, "expansion files the additional lot")).thenIdle(80).thenExecute(() -> {
            var after = current(fixture, id).filed();
            helper.assertTrue(after.entrySet().containsAll(previous.entrySet()), "old filings are unchanged");
            Set<UUID> old = previous.values().stream().map(District.Filing::order)
                .collect(java.util.stream.Collectors.toSet());
            Set<UUID> fresh = after.values().stream().map(District.Filing::order)
                .filter(order -> !old.contains(order)).collect(java.util.stream.Collectors.toSet());
            helper.assertTrue(!fresh.isEmpty(), "expansion supplies new orders");
            helper.assertTrue(fixture.orders().stream().filter(order -> !DistrictGrowthGameTests.Fixture.paving(order))
                .allMatch(order -> fresh.contains(order.id())), "no old house is ordered again");
        }).thenSucceed();
    }

    private static District current(DistrictGrowthGameTests.Fixture fixture, UUID id) {
        var current = Districts.all(fixture.colony).stream().filter(district -> district.id().equals(id)).findFirst();
        fixture.helper.assertTrue(current.isPresent(), "district " + id + " still exists");
        return current.orElse(null);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void mountedLotStartsFromExternalBridge(GameTestHelper helper) {
        // Keep the bridge and its mounted roads away from the earlier printed houses.
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 18, 18, 115);
        var level = fixture.level;
        BlockPos origin = fixture.origin.above(12);
        Set<SurfaceCell> painted = new HashSet<>();
        Set<BlockPos> changed = new HashSet<>();
        Cleanup.on(helper, () -> {
            fixture.close();
            changed.forEach(at -> level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
        });
        for (int x = 0; x < 15; x++) {
            for (int y = 0; y < 15; y++) {
                BlockPos at = origin.offset(x, y, 0);
                level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                changed.add(at);
                painted.add(new SurfaceCell(at, Direction.SOUTH));
            }
            for (int z = 1; z <= 8; z++) {
                BlockPos at = origin.offset(x, -1, z);
                level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                changed.add(at);
                painted.add(new SurfaceCell(at, Direction.UP));
            }
        }
        UUID id = UUID.randomUUID();
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:residential")).orElseThrow();
        var result = Districts.paintSurfaces(level, fixture.colony, id, kind, new CompoundTag(), 9,
            painted, false, false, false, "build");
        helper.assertTrue(result.applied(), "mounted district painted");
        var district = current(fixture, id);
        var lot = district.plan().lots().stream().filter(candidate -> candidate.normal() == Direction.SOUTH
            && !candidate.role().isEmpty()).findFirst().orElseThrow();
        BlockPos frontage = SurfaceRoads.frontage(lot);
        helper.assertTrue(!Districts.mayStart(level, fixture.colony, district, lot, Set.of()),
            "before the bridge the lot cannot start");
        for (int step = 0; step <= 6; step++) {
            BlockPos at = frontage.south(step).below();
            level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            changed.add(at);
        }
        BlockPos far = frontage.south(6);
        fixture.resident.moveTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return DistrictReach.walkable(level, fixture.colony, frontage);
        }, "external bridge connects to colony")).thenExecute(() -> {
            helper.assertTrue(!district.atlas().roads().reachable(level).contains(frontage),
                "district's own street network is still incomplete");
            helper.assertTrue(Districts.mayStart(level, fixture.colony, district, lot, Set.of()),
                "world reachability alone admits the mounted lot");
        }).thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return fixture.orders().stream().anyMatch(order -> order.pattern().contains("mounted_cottage"));
        }, "mounted house construction filed")).thenSucceed();
    }
}
