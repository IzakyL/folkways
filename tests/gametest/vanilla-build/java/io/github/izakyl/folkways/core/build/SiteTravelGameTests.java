package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.resident.api.Going;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.world.api.Closures;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.travel.internal.Faring;
import io.github.izakyl.folkways.core.travel.internal.graph.Roamer;
import io.github.izakyl.folkways.core.travel.internal.graph.Roaming;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.core.work.support.walk.OnFoot;
import io.github.izakyl.folkways.core.work.support.walk.Walking;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class SiteTravelGameTests {
    private static final RefusalKind LOST = () -> "folkways.refusal.labor.no_way_there";

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) { event.register(SiteTravelGameTests.class); }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unreachableSiteMovesRecoverAfterWalkingFails(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos low = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos high = low.above(40);
        floor(level, low);
        floor(level, high);
        ResidentEntity body = body(level, low);
        Runnable reopen = Closures.close(level, BoundingBox.fromCorners(low.offset(-1, -1, -1), high.offset(1, 2, 1)));
        try {
            OnFoot movement = new OnFoot(1, LOST);
            for (BlockPos target : new BlockPos[] {high, low, high}) {
                Set<WorldPos> goals = Set.of(WorldPos.of(level, target));
                movement.setOut(level, body, goals);
                BlockPos start = body.blockPosition();
                Going progress = movement.step(level, body, goals);
                helper.assertTrue(progress instanceof Going.Underway, "walking is tried before relocating");
                helper.assertValueEqual(body.blockPosition(), start, "the first step does not relocate the resident");
                // The isolated floors have no connecting path. Drive the retry window without ticking the body.
                for (int tick = 0; tick < 200 && progress instanceof Going.Underway; tick++) {
                    progress = movement.step(level, body, goals);
                }
                helper.assertTrue(progress instanceof Going.Arrived, "fallback reaches the isolated floor");
                helper.assertValueEqual(body.blockPosition(), target, "the body reaches the actual requested standing cell");
                movement.release(level, body);
            }
        } finally { reopen.run(); body.discard(); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void ordinaryAndCrossSiteTravelCannotTeleportToTheDestination(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos start = helper.absolutePos(new BlockPos(1, 2, 2));
        BlockPos goal = start.offset(5, 0, 0);
        floor(level, start);
        floor(level, goal);
        ResidentEntity body = body(level, start);
        helper.assertFalse(new SiteTravel().toward(level, body, Set.of(goal)), "ordinary travel has no teleport permission");
        helper.assertValueEqual(body.blockPosition(), start, "ordinary travel does not move the body");
        Runnable one = Closures.close(level, BoundingBox.fromCorners(start.offset(-1, -1, -1), start.offset(1, 2, 1)));
        Runnable two = Closures.close(level, BoundingBox.fromCorners(goal.offset(-1, -1, -1), goal.offset(1, 2, 1)));
        try {
            helper.assertFalse(SiteTravel.place(level, body, goal), "two different work areas never authorize a direct jump");
            new SiteTravel().toward(level, body, Set.of(goal));
            helper.assertFalse(body.blockPosition().equals(goal), "an outside goal is never used as the landing cell");
            helper.assertTrue(Math.abs(body.getX() - start.getX()) < 2,
                "any departing jump stays within the original work area");
        } finally { one.run(); two.run(); body.discard(); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unsafeLandingsAndPassengersStayPut(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos start = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos goal = start.offset(2, 0, 0);
        floor(level, start);
        floor(level, goal);
        ResidentEntity body = body(level, start);
        Runnable reopen = Closures.close(level, BoundingBox.fromCorners(start.offset(-1, -1, -1), goal.offset(1, 3, 1)));
        var vehicle = EntityType.PIG.create(level);
        try {
            level.setBlockAndUpdate(goal.below(), Blocks.AIR.defaultBlockState());
            helper.assertFalse(new SiteTravel().toward(level, body, Set.of(goal)), "an unsupported landing is rejected");
            floor(level, goal);
            level.setBlockAndUpdate(goal.above(), Blocks.STONE.defaultBlockState());
            helper.assertFalse(new SiteTravel().toward(level, body, Set.of(goal)), "a head collision is rejected");
            level.setBlockAndUpdate(goal.above(), Blocks.AIR.defaultBlockState());
            vehicle.moveTo(body.position());
            helper.assertTrue(body.startRiding(vehicle, true), "the resident is mounted for the passenger check");
            helper.assertFalse(new SiteTravel().toward(level, body, Set.of(goal)), "a passenger cannot be teleported");
            helper.assertValueEqual(body.blockPosition(), start, "all rejected moves preserve the starting position");
        } finally { body.stopRiding(); reopen.run(); body.discard(); vehicle.discard(); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void anUnderwaterLandingWaitsForWaterBreathing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos start = helper.absolutePos(new BlockPos(1, 2, 2));
        BlockPos goal = start.offset(4, 0, 0);
        floor(level, start);
        floor(level, goal);
        level.setBlock(goal, Blocks.WATER.defaultBlockState(), 2);
        level.setBlock(goal.above(), Blocks.WATER.defaultBlockState(), 2);
        ResidentEntity body = body(level, start);
        Set<WorldPos> goals = Set.of(WorldPos.of(level, goal));
        OnFoot movement = new OnFoot(1, LOST);
        movement.setOut(level, body, goals);
        Going result = movement.step(level, body, goals);
        helper.assertTrue(result instanceof Going.Failed, "an unsafe work destination is refused: " + result);
        movement.release(level, body);
        Runnable reopen = Closures.close(level, BoundingBox.fromCorners(start.offset(-1, -1, -1), goal.offset(1, 3, 1)));
        try {
            helper.assertFalse(SiteTravel.place(level, body, goal), "site relocation does not put a resident underwater");
            body.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.WATER_BREATHING, 600));
            helper.assertTrue(SiteTravel.place(level, body, goal), "water breathing permits the underwater landing");
        } finally {
            reopen.run();
            body.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aLavaLandingStaysUnsafeWithFireResistance(GameTestHelper helper) {
        burningLanding(helper, Blocks.LAVA, 0);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void lavaAtHeadHeightStaysUnsafeWithFireResistance(GameTestHelper helper) {
        burningLanding(helper, Blocks.LAVA, 1);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aMagmaLandingStaysUnsafeWithFireResistance(GameTestHelper helper) {
        burningLanding(helper, Blocks.MAGMA_BLOCK, -1);
    }

    private static void burningLanding(GameTestHelper helper, Block hazard, int height) {
        ServerLevel level = helper.getLevel();
        BlockPos start = helper.absolutePos(new BlockPos(1, 2, 2));
        BlockPos goal = start.offset(4, 0, 0);
        floor(level, start);
        floor(level, goal);
        level.setBlock(goal.above(height), hazard.defaultBlockState(), 2);
        ResidentEntity body = body(level, start);
        Runnable reopen = Closures.close(level, BoundingBox.fromCorners(start.offset(-1, -1, -1), goal.offset(1, 3, 1)));
        try {
            for (boolean fireResistance : new boolean[] {false, true}) {
                if (fireResistance) {
                    body.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 600));
                    helper.assertFalse(body.fireImmune(), "fire resistance does not make the resident fire immune");
                }
                helper.assertFalse(SiteTravel.place(level, body, goal), "site relocation refuses a burning landing");
                helper.assertFalse(new SiteTravel().toward(level, body, Set.of(goal)),
                    "site travel refuses a burning destination");
                helper.assertValueEqual(body.blockPosition(), start, "rejected moves leave the resident in place");
            }
        } finally {
            reopen.run();
            body.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void leavingTheSiteWalksToTheWarehouse(GameTestHelper helper) {
        walkSite(helper, false, false);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void leavingTheSiteWalksAroundAnObstruction(GameTestHelper helper) {
        walkSite(helper, true, false);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void reachableSiteGoalIsWalked(GameTestHelper helper) {
        walkSite(helper, false, true);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void aLedgeCutOffByAWorkAreaIsLeftThroughIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos ledge = helper.absolutePos(new BlockPos(1, 2, 2));
        BlockPos goal = ledge.offset(6, 0, 0);
        for (BlockPos feet : BlockPos.betweenClosed(ledge, goal)) {
            floor(level, feet);
        }
        ResidentEntity body = body(level, ledge);
        level.addFreshEntity(body);
        BoundingBox work = BoundingBox.fromCorners(ledge.offset(1, -1, -1), ledge.offset(4, 2, 1));
        Set<WorldPos> goals = Set.of(WorldPos.of(level, goal));
        Runnable wall = Closures.close(level, new Object(), new Realm.Dimension(level.dimension()), work, true);
        try {
            helper.assertTrue(journey(level, body, goals) instanceof Faring.No, "impassable ground cuts the ledge off");
        } finally { wall.run(); }
        Runnable reopen = Closures.close(level, work);
        level.setBlockAndUpdate(ledge.offset(1, -1, 0), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(ledge.offset(2, -1, 0), Blocks.AIR.defaultBlockState());
        helper.assertTrue(journey(level, body, goals) instanceof Faring.No, "a gap in the floor still cuts it off");
        floor(level, ledge.offset(1, 0, 0));
        floor(level, ledge.offset(2, 0, 0));
        Faring fare = journey(level, body, goals);
        helper.assertTrue(fare instanceof Faring.Yes, "the way out leads through the work area, got " + fare);
        OnFoot movement = new OnFoot(1, LOST);
        movement.setOut(level, body, goals);
        boolean[] arrived = {false};
        helper.runAfterDelay(190, reopen);
        helper.onEachTick(() -> {
            if (!arrived[0]) {
                Going progress = movement.step(level, body, goals);
                helper.assertFalse(progress instanceof Going.Failed, "the resident walks out through the work area");
                arrived[0] = progress instanceof Going.Arrived;
            }
        });
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(arrived[0], "the goal is reached"))
            .thenExecute(() -> {
                movement.release(level, body);
                reopen.run();
                body.discard();
            }).thenSucceed();
    }

    private static Faring journey(ServerLevel level, ResidentEntity body, Set<WorldPos> goals) {
        return new Roaming(level).answered(ways -> ways.journey(body.resident(), WorldPos.of(level, body.blockPosition()),
            goals), List.of(new Roamer(body.routeKind(), body.locomotion(), body)), List.of(), level.getGameTime());
    }

    private static void walkSite(GameTestHelper helper, boolean obstructed, boolean inside) {
        ServerLevel level = helper.getLevel();
        BlockPos start = helper.absolutePos(new BlockPos(1, 2, 2));
        BlockPos edge = start.offset(3, 0, 0);
        BlockPos warehouse = start.offset(7, 0, 0);
        for (BlockPos feet : BlockPos.betweenClosed(start.offset(0, 0, -1), warehouse.offset(1, 0, 3))) {
            floor(level, feet);
        }
        if (obstructed) {
            for (BlockPos wall : BlockPos.betweenClosed(edge.offset(1, 0, -1), edge.offset(1, 2, 1))) {
                level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            }
        }
        ResidentEntity body = body(level, start);
        level.addFreshEntity(body);
        Runnable reopen = Closures.close(level, BoundingBox.fromCorners(start.offset(-1, -1, -1), edge.offset(0, 2, 3)));
        Set<WorldPos> goals = Set.of(WorldPos.of(level, inside ? edge : warehouse));
        OnFoot movement = new OnFoot(1, LOST);
        movement.setOut(level, body, goals);
        helper.assertTrue(movement.step(level, body, goals) instanceof Going.Underway,
            "the resident begins walking to the reachable goal");
        helper.assertValueEqual(body.blockPosition(), start, "the first step does not relocate the resident");
        float walked = body.walkDist;
        boolean[] arrived = {false};
        Vec3[] previous = {body.position()};
        helper.runAfterDelay(190, reopen);
        helper.onEachTick(() -> {
            if (!arrived[0]) {
                Going progress = movement.step(level, body, goals);
                helper.assertTrue(body.position().distanceTo(previous[0]) < 1, "each step is ordinary movement");
                previous[0] = body.position();
                helper.assertFalse(progress instanceof Going.Failed, "the resident keeps walking toward the goal");
                arrived[0] = progress instanceof Going.Arrived;
            }
        });
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(arrived[0], "the goal is reached"))
            .thenExecute(() -> {
                helper.assertTrue(body.walkDist - walked > 1, "physical walking covers the journey");
                movement.release(level, body);
                reopen.run();
                body.discard();
            }).thenSucceed();
    }

    private static ResidentEntity body(ServerLevel level, BlockPos feet) {
        ResidentEntity body = PersonBody.RESIDENT.get().create(level);
        body.moveTo(Vec3.atBottomCenterOf(feet));
        Walking.INSTANCE.fit(body);
        return body;
    }

    private static void floor(ServerLevel level, BlockPos feet) {
        level.setBlockAndUpdate(feet.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(feet, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(feet.above(), Blocks.AIR.defaultBlockState());
    }
}
