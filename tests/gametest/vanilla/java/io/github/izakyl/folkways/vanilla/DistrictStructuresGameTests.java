package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.DistrictDemolition;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.DistrictPreparation;
import io.github.izakyl.folkways.core.build.district.DistrictGroundwork;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.vanilla.groundwork.GroundworkContent;
import java.util.HashMap;
import java.util.HashSet;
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
public final class DistrictStructuresGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictStructuresGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void demolitionPreservesLaterBlocks(GameTestHelper helper) {
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 18, 18, 64);
        fixture.road(18, true);
        UUID id = UUID.randomUUID();
        fixture.paint(id, "residential", fixture.rect(0, 1, 17, 17), new CompoundTag(), "print");
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, id);
        }, "house printed")).thenExecute(() -> {
            var house = Buildings.all(fixture.colony).stream().filter(building ->
                building.settings().getString("district:id").equals(id.toString())
                    && !Set.of("street", "strand", "surface_street", "terrace")
                        .contains(building.settings().getString("district:role"))).findFirst().orElseThrow();
            int floor = house.marks().cells().get("district:ground").getFirst().getY();
            var placed = house.cells().stream().filter(at -> at.getY() >= floor
                && !fixture.level.getBlockState(at).isAir()).toList();
            BlockPos replaced = placed.getFirst();
            BlockPos original = placed.stream().filter(at -> !at.equals(replaced)).findFirst().orElseThrow();
            fixture.level.setBlockAndUpdate(replaced, Blocks.OBSIDIAN.defaultBlockState());
            var empty = house.cells().stream().filter(at -> at.getY() >= floor
                && fixture.level.getBlockState(at).isAir()).findFirst();
            empty.ifPresent(at -> fixture.level.setBlockAndUpdate(at, Blocks.DIAMOND_BLOCK.defaultBlockState()));
            var demolition = DistrictDemolition.plan(fixture.level, fixture.colony,
                Set.of(new SurfaceCell(original, Direction.UP)));
            helper.assertTrue(demolition.apply(fixture.level, fixture.colony, true, UUID.randomUUID()),
                "demolition applies");
            helper.assertTrue(fixture.level.getBlockState(replaced).is(Blocks.OBSIDIAN),
                "replacement block is not demolished");
            empty.ifPresent(at -> helper.assertTrue(fixture.level.getBlockState(at).is(Blocks.DIAMOND_BLOCK),
                "new block in previously empty cell is not demolished"));
            helper.assertTrue(fixture.level.getBlockState(original).isAir(), "original construction removed");
            fixture.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void missingFenceCanBeRetriedAndUnchangedRunsStayFiled(GameTestHelper helper) {
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 20, 20, 96);
        fixture.road(20, true);
        UUID id = UUID.randomUUID();
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:farm")).orElseThrow();
        helper.assertTrue(Districts.paint(fixture.level, fixture.colony, id, kind, new CompoundTag(), 11,
            fixture.rect(2, 2, 12, 12), false, true, false, "print", false,
            Districts.Overlap.BLOCKED, reason -> {}).applied(), "field painted");
        Map<String, UUID> before = new HashMap<>();
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, id);
        }, "fence printed")).thenExecute(() -> {
            var field = fixture.district(id);
            field.filed().forEach((key, filing) -> before.put(key, filing.order()));
            helper.assertTrue(!before.isEmpty(), "field has fence filings");
            var fence = Buildings.all(fixture.colony).stream().filter(building ->
                building.settings().getString("district:role").equals("fence")).findFirst().orElseThrow();
            String key = fence.settings().getString("district:lot");
            fence.cells().stream().filter(at -> !fixture.level.getBlockState(at).isAir())
                .forEach(at -> fixture.level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
            DistrictGrowth.generate(fixture.level, fixture.colony, field, true, false, reason -> {});
            before.remove(key);
        }).thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, id);
        }, "missing fence retried")).thenExecute(() -> {
            var field = fixture.district(id);
            helper.assertTrue(field.filed().entrySet().stream().anyMatch(entry ->
                entry.getKey().startsWith("fence:") && !before.containsValue(entry.getValue().order())),
                "missing fence gets a new filing");
            helper.assertTrue(Districts.paint(fixture.level, fixture.colony, id, kind, new CompoundTag(), 11,
                fixture.rect(14, 2, 2, 2), false, true, false, "print", false,
                Districts.Overlap.BLOCKED, reason -> {}).applied(), "field extended");
            helper.assertTrue(fixture.district(id).filed().entrySet().stream().anyMatch(entry ->
                entry.getValue().order().equals(before.get(entry.getKey()))),
                "unchanged fence run keeps its filing after extension");
            fixture.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void groundworkRepaintResetsStagesAndEraseRemovesZones(GameTestHelper helper) {
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 16, 16, 128);
        var area = fixture.rect(1, 1, 5, 5);
        var district = fixture.paint("groundwork", area);
        var kind = DistrictKinds.find(district.kind()).orElseThrow();
        fixture.level.setBlockAndUpdate(fixture.origin.offset(3, 0, 3), Blocks.DIRT.defaultBlockState());
        fixture.level.setBlockAndUpdate(fixture.origin.offset(3, 1, 3), Blocks.DIRT.defaultBlockState());
        var preparation = new DistrictPreparation(fixture.colony);
        Set<DistrictPreparation.Work> work = new HashSet<>();
        preparation.advance(fixture.level.getServer(), (level, zone, stage, cells, haul) -> work.add(stage));
        helper.assertTrue(work.contains(DistrictPreparation.Work.CLEAR), "initial clearing stage filed");
        var extension = fixture.rect(6, 1, 5, 5);
        fixture.level.setBlockAndUpdate(fixture.origin.offset(8, 0, 3), Blocks.DIRT.defaultBlockState());
        fixture.level.setBlockAndUpdate(fixture.origin.offset(8, 1, 3), Blocks.DIRT.defaultBlockState());
        helper.assertTrue(Districts.paint(fixture.level, fixture.colony, district.id(), kind, new CompoundTag(),
            11, extension, false, true, false, "", false, Districts.Overlap.BLOCKED, reason -> {}).applied(),
            "groundwork extended");
        work.clear();
        preparation.advance(fixture.level.getServer(), (level, zone, stage, cells, haul) -> work.add(stage));
        helper.assertTrue(work.contains(DistrictPreparation.Work.CLEAR), "extension reopens clearing stage");
        UUID zone = DistrictGroundwork.zone(district.id(), DistrictGroundwork.Stage.CLEAR);
        var front = ColonyFront.of(fixture.colony);
        front.putZone(fixture.level, zone, GroundworkContent.ZONE, Set.of(fixture.origin.offset(8, 0, 3)),
            ColonySettings.empty());
        helper.assertTrue(front.zone(zone).isPresent(), "stage zone exists before erase");
        var all = new HashSet<>(area);
        all.addAll(extension);
        helper.assertTrue(Districts.paint(fixture.level, fixture.colony, district.id(), kind, new CompoundTag(),
            11, all, true, true, false, "", false, Districts.Overlap.BLOCKED, reason -> {}).applied(),
            "entire district erased");
        helper.assertTrue(front.zone(zone).isEmpty(), "erasing removes groundwork stage zone");
        helper.assertTrue(Districts.all(fixture.colony).stream().noneMatch(d -> d.id().equals(district.id())),
            "district removed");
        fixture.close();
        helper.succeed();
    }
}
