package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.resident.api.Gait;
import io.github.izakyl.folkways.core.work.support.walk.Walking;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class ResidentFastWalkGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ResidentFastWalkGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void speedFollowsSurface(GameTestHelper helper) {
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 16, 4);
        try {
            var body = fixture.resident;
            Walking.INSTANCE.fit(body);
            body.setOnGround(true);
            var control = body.getMoveControl();
            control.setWantedPosition(body.getX() + 4, body.getY(), body.getZ(), 1);
            control.tick();
            float ordinary = body.getSpeed();
            fixture.level.setBlockAndUpdate(fixture.origin.below(), Blocks.STONE_BRICKS.defaultBlockState());
            control.setWantedPosition(body.getX() + 4, body.getY(), body.getZ(), 1);
            control.tick();
            helper.assertTrue(ordinary > 0 && body.getSpeed() > ordinary
                && Math.abs(body.getSpeed() / ordinary - Gait.multiplier(fixture.level, fixture.origin)) < 0.01,
                "resident's walking speed follows the block beneath it");
        } finally {
            fixture.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void prefersPavedRoute(GameTestHelper helper) {
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 20, 6);
        try {
            var body = fixture.resident;
            var start = fixture.origin.south(2);
            var goal = start.east(18);
            body.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
            Walking.INSTANCE.fit(body);
            body.setOnGround(true);
            for (int x = 2; x <= 16; x++) {
                fixture.level.setBlockAndUpdate(start.east(x), Blocks.STONE.defaultBlockState());
                fixture.level.setBlockAndUpdate(start.east(x).above(), Blocks.STONE.defaultBlockState());
                fixture.level.setBlockAndUpdate(start.east(x).north().below(), Blocks.STONE_BRICKS.defaultBlockState());
            }
            fixture.level.setBlockAndUpdate(start.east().north().below(), Blocks.STONE_BRICKS.defaultBlockState());
            fixture.level.setBlockAndUpdate(goal.west().north().below(), Blocks.STONE_BRICKS.defaultBlockState());
            var path = body.getNavigation().createPath(goal, 0);
            helper.assertTrue(path != null && path.canReach(), "both sides of the wall lead to the goal");
            for (int i = 0; i < path.getNodeCount(); i++) {
                var at = path.getNodePos(i);
                if (at.getX() >= start.getX() + 4 && at.getX() <= start.getX() + 14) {
                    helper.assertTrue(at.getZ() < start.getZ(), "resident chooses paved side: " + at.subtract(start));
                }
            }
        } finally {
            fixture.close();
        }
        helper.succeed();
    }
}
