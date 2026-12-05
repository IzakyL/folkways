package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.core.world.api.RoomUses;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class SpacesGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SpacesGameTests.class);
    }

    private static void tickSurveys(HousingRooms spaces) {
        for (int i = 0; i < 100; i++) {
            spaces.tick();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void farmHydration(GameTestHelper helper) throws ReflectiveOperationException {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        Set<BlockPos> ground = new HashSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(2, 0, 2))) {
            ground.add(pos.immutable());
            level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
        }
        var farm = RoomUses.spaces().stream().filter(use -> use.id().getPath().equals("farm")).findFirst().orElseThrow();
        HousingRooms spaces = new HousingRooms();
        spaces.refreshSpaces(level, Map.of(farm, List.of(ground)), Set.of());
        tickSurveys(spaces);
        var before = spaces.spacesAt(level, origin.above()).getFirst();
        for (BlockPos pos : ground) {
            level.setBlockAndUpdate(pos, Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
            level.setBlockAndUpdate(pos.above(), Blocks.WHEAT.defaultBlockState());
        }
        level.setBlockAndUpdate(origin.north(), Blocks.WATER.defaultBlockState());
        level.setBlockAndUpdate(origin.north().above(), Blocks.BEEHIVE.defaultBlockState());
        BlockWatch.flush(level.getServer());
        helper.assertTrue(spaces.spacesAt(level, origin.above()).getFirst() == before, "previous grade remains");
        tickSurveys(spaces);
        var after = spaces.spacesAt(level, origin.above()).getFirst();
        helper.assertTrue(after.criteria().get("hydration") > before.criteria().get("hydration"), "hydration");
        helper.assertTrue(after.room().grade().tier > before.room().grade().tier, "improved farm");
        for (var space : List.of(before, after)) {
            helper.assertValueEqual(List.copyOf(space.criteria().keySet()), farm.criteria(), "criteria in the data's order");
            var advice = (net.minecraft.network.chat.contents.TranslatableContents) space.room().advice().getContents();
            helper.assertTrue(advice.getKey().startsWith("folkways.room.advice"), "the farm says what would raise it");
        }
        helper.assertValueEqual(spaces.surveyedSpaces(level), List.of(after),
            "the service-space reader sees the incrementally updated grade");
        var counter = HousingRooms.class.getDeclaredMethod("spaceSurveys");
        counter.setAccessible(true);
        int count = (int) counter.invoke(spaces);
        spaces.refreshSpaces(level, Map.of(farm, List.of(Set.copyOf(ground))), Set.of());
        tickSurveys(spaces);
        helper.assertValueEqual(counter.invoke(spaces), count, "unchanged farm is not surveyed again");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void distantBeeAndRoofInvalidate(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos floor = helper.absolutePos(new BlockPos(5, 2, 5));
        level.setBlockAndUpdate(floor, Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(floor.offset(3, 1, 0), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(floor.above(5), Blocks.AIR.defaultBlockState());
        var use = new RoomUses.Use(net.minecraft.resources.ResourceLocation.parse("folkways_test:probes"),
            null, List.of(), List.of("test"), "facility", "", List.of("bees", "shelter"), Map.of());
        HousingRooms spaces = new HousingRooms();
        spaces.refreshSpaces(level, Map.of(use, List.of(Set.of(floor))), Set.of());
        tickSurveys(spaces);
        var before = spaces.spacesAt(level, floor.above()).getFirst();
        helper.assertValueEqual(before.criteria().get("bees"), 0, "no hive");
        helper.assertValueEqual(before.criteria().get("shelter"), 0, "open sky");
        level.setBlockAndUpdate(floor.offset(3, 1, 0), Blocks.BEEHIVE.defaultBlockState());
        level.setBlockAndUpdate(floor.above(5), Blocks.STONE.defaultBlockState());
        BlockWatch.flush(level.getServer());
        tickSurveys(spaces);
        helper.assertValueEqual(spaces.spacesAt(level, floor.above()).getFirst().criteria().get("bees"), 4,
            "hive outside original watch");
        helper.runAfterDelay(10, () -> {
            try {
                helper.assertTrue(!level.canSeeSky(floor.above()), "sky light propagated");
                tickSurveys(spaces);
                var after = spaces.spacesAt(level, floor.above()).getFirst();
                helper.assertValueEqual(after.criteria().get("shelter"), 4, "roof above original watch");
                helper.succeed();
            } finally {
                spaces.clear();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void pastureFence(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        Set<BlockPos> ground = new HashSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(2, 0, 2))) {
            ground.add(pos.immutable());
            level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
        }
        var pasture = RoomUses.spaces().stream().filter(use -> use.id().getPath().equals("pasture"))
            .findFirst().orElseThrow();
        HousingRooms spaces = new HousingRooms();
        spaces.refreshSpaces(level, Map.of(pasture, List.of(ground)), Set.of());
        tickSurveys(spaces);
        var before = spaces.spacesAt(level, origin.above()).getFirst();
        for (BlockPos pos : ground) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (!ground.contains(pos.relative(side))) {
                    level.setBlockAndUpdate(pos.relative(side).above(), Blocks.OAK_FENCE.defaultBlockState());
                }
            }
        }
        BlockWatch.flush(level.getServer());
        tickSurveys(spaces);
        var after = spaces.spacesAt(level, origin.above()).getFirst();
        helper.assertValueEqual(before.criteria().get("enclosure"), 0, "open pasture");
        helper.assertValueEqual(after.criteria().get("enclosure"), 4, "closed pasture");
        helper.succeed();
    }
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void cropsNeverSlow(GameTestHelper helper) {
        for (int tier = 0; tier <= 4; tier++) {
            helper.assertTrue(HousingRooms.cropFactor(tier) >= 1, "growth never slower than vanilla");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void mineWork(GameTestHelper helper) throws ReflectiveOperationException {
        var level = helper.getLevel();
        var colony = io.github.izakyl.folkways.core.colony.api.Colonies.mint(level.getServer());
        var living = colony.service(LivingContent.ID, LivingPresence.class).orElseThrow();
        var field = LivingPresence.class.getDeclaredField("rooms");
        field.setAccessible(true);
        var spaces = (HousingRooms) field.get(living);
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        Set<BlockPos> area = new HashSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(2, 0, 2))) {
            area.add(pos.immutable());
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos.above(2), Blocks.GLOWSTONE.defaultBlockState());
        }
        level.setBlockAndUpdate(origin, Blocks.RAIL.defaultBlockState());
        var mine = RoomUses.spaces().stream().filter(use -> use.id().getPath().equals("mine")).findFirst().orElseThrow();
        helper.runAfterDelay(5, () -> {
            try {
                io.github.izakyl.folkways.core.world.api.Fields.event(level, "mine-test",
                    new io.github.izakyl.folkways.core.world.api.Fields.Source(
                        io.github.izakyl.folkways.core.world.api.Fields.SAFETY, origin, 4, 8, level.getGameTime(),
                        level.getGameTime() + 100, false));
                spaces.refreshSpaces(level, Map.of(mine, List.of(area)), Set.of(origin));
                tickSurveys(spaces);
                var effects = living.effects(java.util.UUID.randomUUID(), level, origin.east());
                var building = io.github.izakyl.folkways.core.build.BuildContent.VOCATION;
                var workload = io.github.izakyl.folkways.core.work.api.Workload.DIG;
                var stat = io.github.izakyl.folkways.core.effect.Stats.WORK_SPEED;
                helper.assertTrue(effects.value(stat, building, workload) > 1, "digging is faster in the mine");
                helper.assertValueEqual(effects.value(stat, building,
                    io.github.izakyl.folkways.core.work.api.Workload.PLACE), 1.0, "placing is not faster");
                helper.succeed();
            } finally {
                colony.raze();
            }
        });
    }

}
