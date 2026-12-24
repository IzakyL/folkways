package io.github.izakyl.folkways.vanilla.person.walk;

import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ResidentStopGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ResidentStopGameTests.class);
    }

    // A door shutting behind a resident asks its walk for a new path up to a second later (issue #107).
    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aChangeOnTheWayCannotWalkASleeperOutOfBed(GameTestHelper helper) {
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 6; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        BlockPos foot = new BlockPos(2, 1, 2);
        helper.setBlock(foot.south(), bed.setValue(BedBlock.PART, BedPart.HEAD));
        helper.setBlock(foot, bed.setValue(BedBlock.PART, BedPart.FOOT));
        var level = helper.getLevel();
        var body = PersonBody.RESIDENT.get().create(level);
        Cleanup.on(helper, body::discard);
        body.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(foot.east())));
        level.addFreshEntity(body);
        var navigation = body.getNavigation();
        BlockPos away = helper.absolutePos(new BlockPos(9, 1, 2));
        Vec3[] pillow = {null};
        helper.startSequence().thenIdle(25).thenExecute(() -> {
            helper.assertTrue(navigation.moveTo(navigation.createPath(away, 0), 1), "the resident sets off");
            navigation.recomputePath();
            navigation.recomputePath();
            helper.assertFalse(navigation.shouldRecomputePath(away), "a second change waits for its turn");
            navigation.stop();
            WorkGesture.LIE.perform(body, 0, helper.absolutePos(foot));
        }).thenIdle(5).thenExecute(() -> pillow[0] = body.position()).thenIdle(35).thenExecute(() -> {
            helper.assertTrue(navigation.isDone(), "the abandoned walk stays abandoned");
            helper.assertTrue(body.isSleeping() && body.position().distanceTo(pillow[0]) < .1,
                "the sleeper is still in bed, not at " + body.position().subtract(pillow[0]));
        }).thenSucceed();
    }
}
