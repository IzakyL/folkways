package io.github.izakyl.folkways.core.travel.internal.graph;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.work.support.walk.Walking;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GraphTerrainGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(GraphTerrainGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void questHarvestRetiresPublishedRoute(GameTestHelper helper) {
        var level = helper.getLevel();
        for (int x = 0; x <= 14; x++) {
            for (int z = 0; z <= 2; z++) {
                helper.setBlock(x, 1, z, Blocks.DIRT);
                helper.setBlock(x, 2, z, Blocks.AIR);
                helper.setBlock(x, 3, z, Blocks.AIR);
            }
        }
        var body = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 2, 1));
        var kind = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "resident");
        WorldPos from = WorldPos.of(level, helper.absolutePos(new BlockPos(1, 2, 1)));
        WorldPos to = from.at(helper.absolutePos(new BlockPos(13, 2, 1)));
        Waypoints net = new Waypoints(new EdgeTerrain(level, from.realm(), Bulk.of(body)));
        try {
            Quest quest = new Quest(level, net, new Roamer(kind, Walking.INSTANCE, body),
                Ask.of(kind, from, Set.of(to)).orElseThrow(), 0);
            helper.assertTrue(quest.step(0) == Quest.State.FOUND, "the survey finds the corridor");
            int start = net.reaching(from.cell().asLong());
            int goal = net.reaching(to.cell().asLong());
            net.freeze(0);
            helper.assertTrue(net.joins(start, goal, 0), "the harvested route is published");
            helper.setBlock(7, 1, 1, Blocks.STONE_BRICKS);
            helper.assertTrue(net.retireTerrain() && !net.joins(start, goal, 1),
                "the actual harvested edge is retired by a floor change before deferred dispatch");
        } finally {
            net.closeTerrain();
            body.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void bentPathAndPaving(GameTestHelper helper) {
        var level = helper.getLevel();
        Waypoints net = new Waypoints(new EdgeTerrain(level, Realm.of(level), new Bulk(1, 2)));
        try {
            BlockPos a = helper.absolutePos(new BlockPos(1, 2, 1));
            BlockPos b = a.east(8);
            BlockPos turn = a.south(5);
            BlockPos endTurn = b.south(5);
            BlockPos unrelated = a.north(10);
            BlockPos otherEnd = unrelated.east(8);
            BlockPos floor = turn.east(4).below();
            level.setBlockAndUpdate(floor, Blocks.DIRT.defaultBlockState());
            int from = net.pin(a.asLong(), 0);
            int to = net.pin(b.asLong(), 0);
            int other = net.pin(unrelated.asLong(), 0);
            int far = net.pin(otherEnd.asLong(), 0);
            LongSet witnessed = Waypoints.together(net.witness(a.asLong(), turn.asLong()),
                Waypoints.together(net.witness(turn.asLong(), endTurn.asLong()),
                    net.witness(endTurn.asLong(), b.asLong())));
            net.link(from, to, 40, 0, witnessed);
            net.link(to, from, 40, 0, witnessed);
            net.link(other, far, 40, 0);
            net.remember(turn.asLong(), from, 0, witnessed);
            net.freeze(0);
            level.setBlockAndUpdate(a.east(4), Blocks.STONE.defaultBlockState());
            helper.assertTrue(!net.retireTerrain(), "the chord through the bend is not watched");
            level.setBlockAndUpdate(floor, Blocks.STONE_BRICKS.defaultBlockState());
            helper.assertTrue(net.retireTerrain(), "paving the actual route retires its old costs");
            helper.assertTrue(!net.joins(from, to, 1) && !net.joins(to, from, 1)
                && net.joins(other, far, 1) && !net.knows(turn.asLong()),
                "only the affected edge directions and attachments are retired");
            net.link(from, to, 25, 2, witnessed);
            net.freeze(2);
            level.setBlockAndUpdate(turn.east(4).above(), Blocks.STONE.defaultBlockState());
            helper.assertTrue(net.retireTerrain() && !net.joins(from, to, 3),
                "a new obstacle above the surveyed route retires the rediscovered edge without a resident strike");
        } finally {
            net.closeTerrain();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void mergedEdgeAndSectionRebuild(GameTestHelper helper) {
        var level = helper.getLevel();
        Waypoints net = new Waypoints(new EdgeTerrain(level, Realm.of(level), new Bulk(1, 2)));
        try {
            BlockPos a = helper.absolutePos(new BlockPos(1, 2, 1));
            BlockPos b = a.east(6);
            BlockPos c = b.east(6);
            int left = net.pin(a.asLong(), 0);
            int middle = net.admit(b.asLong(), 0);
            int right = net.pin(c.asLong(), 0);
            BlockPos bend = a.south(4);
            level.setBlockAndUpdate(bend.below(), Blocks.DIRT.defaultBlockState());
            LongSet curve = Waypoints.together(net.witness(a.asLong(), bend.asLong()),
                net.witness(bend.asLong(), b.asLong()));
            net.link(left, middle, 20, 0, curve);
            net.link(middle, left, 20, 0, curve);
            net.link(middle, right, 20, 0);
            net.link(right, middle, 20, 0);
            helper.assertTrue(net.straighten(0) == 1, "the middle waypoint is merged");
            net.freeze(0);
            level.setBlockAndUpdate(bend.below(), Blocks.STONE.defaultBlockState());
            helper.assertTrue(net.retireTerrain() && !net.joins(left, right, 1),
                "the merged edge retains the original bend dependency");
            net.link(left, right, 40, 2);
            net.freeze(2);
            BlockWatch.loaded(level, level.getChunkAt(a));
            helper.assertTrue(net.retireTerrain() && !net.joins(left, right, 3),
                "a section rebuild retires the cached edge even without a reported write");
        } finally {
            net.closeTerrain();
        }
        helper.succeed();
    }
}
