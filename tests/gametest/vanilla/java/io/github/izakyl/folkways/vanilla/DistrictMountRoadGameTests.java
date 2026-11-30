package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.build.district.SurfaceRoads;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictMountRoadGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictMountRoadGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1000)
    public static void bracedWalkwayAttaches(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos feet = helper.absolutePos(new BlockPos(2, 1, 2)).atY(100);
        SurfaceCell upper = new SurfaceCell(feet.north(4).below(), Direction.SOUTH);
        SurfaceCell lower = new SurfaceCell(upper.block().below(3), Direction.SOUTH);
        for (SurfaceCell anchor : Set.of(upper, lower)) {
            level.setBlockAndUpdate(anchor.block(), Blocks.STONE.defaultBlockState());
        }
        try {
            var pattern = Patterns.find(ResourceLocation.parse("folkways_vanilla:district_wall_walkway")).orElseThrow();
            var hint = new Hint.Zone(feet, feet);
            var drawn = pattern.drawOn(new Commission(hint, Chosen.defaults(pattern.knobs()), pattern.capture(level, hint),
                Direction.SOUTH, 0, Direction.SOUTH, Set.of(upper, lower)));
            helper.assertTrue(drawn instanceof Drawn.Ready, "the deck and diagonal brace attach to the wall: " + drawn);
            var ready = (Drawn.Ready) drawn;
            Set<BlockPos> built = new HashSet<>();
            ready.draft().cells().stream().filter(cell -> cell.state().is(Blocks.OAK_PLANKS))
                .forEach(cell -> built.add(ready.corner().offset(cell.offset())));
            helper.assertTrue(built.contains(feet.below()) && built.contains(lower.block().south()),
                "the walkway has a horizontal deck and a brace touching the lower anchor");
            helper.succeed();
        } finally {
            for (SurfaceCell anchor : Set.of(upper, lower)) {
                level.setBlockAndUpdate(anchor.block(), Blocks.AIR.defaultBlockState());
            }
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1000)
    public static void verticalLadderIsAStreet(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos bottom = helper.absolutePos(new BlockPos(2, 1, 2)).atY(100);
        BlockPos root = bottom.south();
        Set<BlockPos> changed = new HashSet<>();
        Map<BlockPos, SurfaceRoads.Street> streets = new HashMap<>();
        level.setBlockAndUpdate(root.below(), Blocks.STONE.defaultBlockState());
        changed.add(root.below());
        streets.put(root, new SurfaceRoads.Street(new SurfaceCell(root.below(), Direction.UP), "", root));
        var pattern = Patterns.find(ResourceLocation.parse("folkways_vanilla:district_cliff_ladder")).orElseThrow();
        try {
            BlockPos parent = root;
            for (int height = 0; height < 4; height++) {
                BlockPos feet = bottom.above(height);
                SurfaceCell anchor = new SurfaceCell(feet.north(), Direction.SOUTH);
                level.setBlockAndUpdate(anchor.block(), Blocks.STONE.defaultBlockState());
                changed.add(anchor.block());
                streets.put(feet, new SurfaceRoads.Street(anchor, "district_cliff_ladder", parent));
                var hint = new Hint.Zone(feet, feet);
                var drawn = pattern.drawOn(new Commission(hint, Chosen.defaults(pattern.knobs()),
                    pattern.capture(level, hint), Direction.SOUTH, 0, Direction.SOUTH, Set.of(anchor)));
                helper.assertTrue(drawn instanceof Drawn.Ready, "ladder attaches to the wall: " + drawn);
                var ready = (Drawn.Ready) drawn;
                var state = ready.draft().cells().stream().filter(cell -> ready.corner().offset(cell.offset()).equals(feet))
                    .findFirst().orElseThrow().state();
                helper.assertTrue(state.is(Blocks.LADDER) && state.getValue(LadderBlock.FACING) == Direction.SOUTH,
                    "ladder faces away from the wall");
                level.setBlockAndUpdate(feet, state);
                changed.add(feet);
                parent = feet;
            }
            SurfaceRoads network = new SurfaceRoads(streets);
            BlockPos top = bottom.above(3);
            helper.assertTrue(network.reaches(top, at -> true) && network.reachable(level).contains(top),
                "vertical ladder edges lead from the floor to the top");
            level.setBlockAndUpdate(bottom.above(), Blocks.AIR.defaultBlockState());
            helper.assertTrue(!network.reachable(level).contains(top), "a missing rung cuts the street");
            helper.succeed();
        } finally {
            changed.forEach(at -> level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
        }
    }
}
