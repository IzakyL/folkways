package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.api.StandingBuildings;
import io.github.izakyl.folkways.core.build.api.StandingBuildings.Status;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.testing.TestFrame;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandingBuildingsGameTests {

    // Two stones under a bed; its script registers the bed and a one-cell facility at the anchor.
    private static final ResourceLocation STATION = ResourceLocation.parse("folkways_core:blueprint/post_undo");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(StandingBuildingsGameTests.class);
    }

    /** Places the blueprint's file as vanilla does and returns its lowest corner. */
    private static BlockPos place(ServerLevel level, BlockPos pivot, Rotation rotation) {
        var template = new StructureTemplate();
        template.load(level.holderLookup(Registries.BLOCK), Templates.blueprint(STATION).orElseThrow());
        var settings = new StructurePlaceSettings().setRotation(rotation);
        template.placeInWorld(level, pivot, pivot, settings, level.getRandom(), Block.UPDATE_CLIENTS);
        var box = template.getBoundingBox(settings, pivot);
        return new BlockPos(box.minX(), box.minY(), box.minZ());
    }

    private static Building only(GameTestHelper helper, Colony colony) {
        helper.assertValueEqual(Buildings.all(colony).size(), 1, "recorded buildings");
        return Buildings.all(colony).getFirst();
    }

    private static UUID facility(Building building) {
        return building.ledger().stream().map(Building.Entry::path).filter(path -> path.startsWith("facilities/"))
            .map(path -> UUID.fromString(path.substring("facilities/".length()))).findFirst().orElseThrow();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void adoptsOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            var anchor = place(level, helper.absolutePos(new BlockPos(3, 1, 3)), Rotation.NONE);
            var first = StandingBuildings.adopt(colony, level, STATION, anchor, Rotation.NONE, "Station");
            helper.assertValueEqual(first.status(), Status.ADOPTED, "first call");
            helper.assertValueEqual(first.problems(), List.of(), "script problems");
            helper.assertValueEqual(first.missing(), 0, "missing blocks");
            var building = only(helper, colony);
            helper.assertValueEqual(first.building().orElseThrow(), building.id(), "returned building");
            helper.assertValueEqual(building.name(), "Station", "name");
            helper.assertValueEqual(building.ledger().size(), 2, "bed and facility registered");
            helper.assertTrue(colony.claim(facility(building)).isPresent(), "facility created");

            // Dropping the cache makes the second call read the saved record, as after a restart.
            Buildings.unload(colony, level.getServer());
            Buildings.rename(colony, building.id(), "Renamed");
            var second = StandingBuildings.adopt(colony, level, STATION, anchor, Rotation.NONE, "Station");
            helper.assertValueEqual(second.status(), Status.ALREADY_RECORDED, "second call");
            helper.assertValueEqual(second.building(), first.building(), "same building");
            var kept = only(helper, colony);
            helper.assertValueEqual(kept.name(), "Renamed", "record left alone");
            helper.assertValueEqual(kept.ledger(), building.ledger(), "script did not run again");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void adoptsEveryRotation(GameTestHelper helper) {
        var level = helper.getLevel();
        var pivot = helper.absolutePos(new BlockPos(3, 1, 3));
        for (Rotation rotation : Rotation.values()) {
            var colony = Colonies.mint(level.getServer());
            try {
                var anchor = place(level, pivot, rotation);
                var result = StandingBuildings.adopt(colony, level, STATION, anchor, rotation, "");
                helper.assertValueEqual(result.status(), Status.ADOPTED, rotation + " status");
                helper.assertValueEqual(result.missing(), 0, rotation + " missing blocks");
                helper.assertValueEqual(result.problems(), List.of(), rotation + " problems");
                var building = only(helper, colony);
                helper.assertValueEqual(building.name(), "post_undo", "a blank name takes the file's");
                helper.assertValueEqual(building.facing(), rotation.rotate(Direction.NORTH), rotation + " facing");
                var east = pivot.offset(StructureTemplate.transform(new BlockPos(1, 0, 0), Mirror.NONE, rotation,
                    BlockPos.ZERO));
                helper.assertValueEqual(Set.copyOf(building.cells()),
                    Set.of(pivot, east, pivot.above(), east.above()), rotation + " cells");
                helper.assertValueEqual(building.ledger().size(), 2, rotation + " registrations");
                helper.assertTrue(colony.claim(facility(building)).isPresent(), rotation + " facility");
                building.cells().forEach(cell ->
                    level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
            } finally {
                colony.raze();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void refusesUnloadedCells(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            // The eastern half lies in the next chunk.
            var anchor = new BlockPos(1_200_015, helper.absolutePos(BlockPos.ZERO).getY(), 1_200_000);
            level.getChunk(anchor);
            helper.assertTrue(level.hasChunkAt(anchor) && !level.hasChunkAt(anchor.east()), "half is loaded");
            var refused = StandingBuildings.adopt(colony, level, STATION, anchor, Rotation.NONE, "Station");
            helper.assertValueEqual(refused.status(), Status.UNLOADED, "half-loaded structure");
            helper.assertTrue(refused.building().isEmpty() && Buildings.all(colony).isEmpty(), "nothing recorded");
            helper.assertTrue(!level.hasChunkAt(anchor.east()), "the call loads no chunk");
            level.getChunk(anchor.east());
            place(level, anchor, Rotation.NONE);
            helper.assertValueEqual(StandingBuildings.adopt(colony, level, STATION, anchor, Rotation.NONE, "Station")
                .status(), Status.ADOPTED, "once loaded");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void toleratesDamageButNotAnotherPlace(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            var anchor = helper.absolutePos(new BlockPos(3, 1, 3));
            level.setBlockAndUpdate(anchor, Blocks.STONE.defaultBlockState());
            var wrong = StandingBuildings.adopt(colony, level, STATION, anchor, Rotation.NONE, "Station");
            helper.assertValueEqual(wrong.status(), Status.MISMATCHED, "one block of four");
            helper.assertValueEqual(wrong.missing(), 3, "missing blocks");
            helper.assertTrue(Buildings.all(colony).isEmpty(), "nothing recorded");
            level.setBlockAndUpdate(anchor.east(), Blocks.STONE.defaultBlockState());
            var damaged = StandingBuildings.adopt(colony, level, STATION, anchor, Rotation.NONE, "Station");
            helper.assertValueEqual(damaged.status(), Status.ADOPTED, "half stands");
            helper.assertValueEqual(damaged.missing(), 2, "the bed is missing");
            var building = only(helper, colony);
            helper.assertValueEqual(Set.copyOf(building.cells()), Set.of(anchor, anchor.east()), "standing cells");
            helper.assertValueEqual(building.ledger().size(), 1, "only the facility is registered");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void reportsRefusalsAndScriptProblems(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            var anchor = place(level, helper.absolutePos(new BlockPos(3, 1, 3)), Rotation.NONE);
            helper.assertValueEqual(StandingBuildings.adopt(colony, level,
                ResourceLocation.parse("folkways_core:blueprint/absent"), anchor, Rotation.NONE, "").status(),
                Status.UNKNOWN_BLUEPRINT, "unknown id");
            Runnable uninstall = TestFrame.stored(level, anchor).install(true);
            try {
                helper.assertValueEqual(StandingBuildings.adopt(colony, level, STATION, anchor, Rotation.NONE, "")
                    .status(), Status.MOVING_STRUCTURE, "aboard a moving structure");
            } finally {
                uninstall.run();
            }
            helper.assertTrue(Buildings.all(colony).isEmpty(), "refusals record nothing");
            var broken = StandingBuildings.adopt(colony, level,
                ResourceLocation.parse("folkways_core:blueprint/post_broken"), anchor, Rotation.NONE, "Broken");
            helper.assertValueEqual(broken.status(), Status.ADOPTED, "a broken script keeps the record");
            helper.assertValueEqual(broken.problems().size(), 1, "script problems " + broken.problems());
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void respectsScriptPermission(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var old = FolkwaysConfig.BUILDING_SCRIPTS.get();
        try {
            FolkwaysConfig.BUILDING_SCRIPTS.set(FolkwaysConfig.BuildingScripts.OFF);
            var anchor = place(level, helper.absolutePos(new BlockPos(3, 1, 3)), Rotation.NONE);
            var result = StandingBuildings.adopt(colony, level, STATION, anchor, Rotation.NONE, "Station");
            helper.assertValueEqual(result.status(), Status.ADOPTED, "recorded without its script");
            helper.assertTrue(only(helper, colony).ledger().isEmpty(), "script did not run");
        } finally {
            FolkwaysConfig.BUILDING_SCRIPTS.set(old);
            colony.raze();
        }
        helper.succeed();
    }
}
