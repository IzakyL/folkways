package io.github.izakyl.folkways.vanilla.combat;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ThreatMapGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ThreatMapGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void queriesReturnIndependentLists(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 near = at(helper, 5, 5);
        var zombie = place(helper, EntityType.ZOMBIE.create(level), near);
        AABB small = AABB.ofSize(near, 12, 12, 12);
        var local = ThreatMap.find(level, small, mob -> true);
        helper.assertTrue(local.contains(zombie), "the local scan includes nearby monsters");
        local.clear();
        helper.assertTrue(ThreatMap.any(level, small, mob -> mob == zombie),
            "callers can sort or discard their own results without altering the index");
        helper.succeed();
    }

    @GameTest(template = "sight_range")
    public static void movementAndMembershipChangesReachWarmQueriesImmediately(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 near = at(helper, 2, 2);
        Vec3 far = at(helper, 60, 2);
        AABB box = AABB.ofSize(near, 4, 4, 4);
        place(helper, EntityType.COW.create(level), near);
        var zombie = place(helper, EntityType.ZOMBIE.create(level), far);
        helper.assertFalse(ThreatMap.any(level, box, mob -> true), "a cow alone is not a potential threat");

        zombie.moveTo(near);
        helper.assertValueEqual(ThreatMap.find(level, box, mob -> true), List.of(zombie),
            "an enemy crossing sections enters a previously empty search in the same tick");
        zombie.moveTo(near.add(2.1, 0, 0));
        helper.assertTrue(ThreatMap.any(level, box, mob -> mob == zombie),
            "a mob whose bounds overlap counts even with its center outside");
        zombie.moveTo(near.add(2.9, 0, 0));
        helper.assertFalse(ThreatMap.any(level, box, mob -> true), "the search respects the exact bounds");
        zombie.moveTo(far);

        var husk = place(helper, EntityType.HUSK.create(level), near);
        helper.assertValueEqual(ThreatMap.find(level, box, mob -> true), List.of(husk),
            "a newly added mob replaces the one that left the area");
        husk.discard();
        helper.assertFalse(ThreatMap.any(level, box, mob -> true), "discarded mobs leave immediately");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void observersDecideHostilityAndSightIndependently(GameTestHelper helper) {
        var level = helper.getLevel();
        var first = place(helper, PersonBody.RESIDENT.get().create(level), at(helper, 4, 4));
        var second = place(helper, PersonBody.RESIDENT.get().create(level), at(helper, 8, 8));
        var target = place(helper, EntityType.ENDERMAN.create(level), at(helper, 8, 4));
        target.setGlowingTag(true);
        AABB bounds = target.getBoundingBox().inflate(2);
        helper.assertFalse(ThreatMap.any(level, bounds, mob -> Threats.hostile(mob, first)),
            "the enderman begins neutral");
        target.setTarget(first);
        helper.assertTrue(ThreatMap.any(level, bounds, mob -> Threats.hostile(mob, first)),
            "new aggression takes effect even on a repeated query");
        helper.assertFalse(ThreatMap.any(level, bounds, mob -> Threats.hostile(mob, second)),
            "a different observer is still safe");

        helper.setBlock(new BlockPos(6, 2, 4), Blocks.STONE);
        helper.setBlock(new BlockPos(6, 3, 4), Blocks.STONE);
        helper.assertTrue(ThreatMap.find(level, bounds, mob -> ThreatMap.sees(second, mob)).contains(target),
            "the second observer sees down the open lane");
        helper.assertFalse(ThreatMap.any(level, bounds, mob -> ThreatMap.sees(first, mob)),
            "a nearby observer cannot see through the wall");
        helper.succeed();
    }

    @GameTest(template = "sight_range")
    public static void blockedObserversYieldToAFartherLookout(GameTestHelper helper) {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var threats = new ThreatMap(colony);
        var target = place(helper, EntityType.HUSK.create(level), at(helper, 14, 3));
        target.setNoGravity(true);
        target.setGlowingTag(true);
        helper.setBlock(new BlockPos(12, 2, 3), Blocks.STONE);
        helper.setBlock(new BlockPos(12, 3, 3), Blocks.STONE);
        for (int x = 4; x < 12; x++) {
            Mob observer = resident(helper, colony, x);
            helper.assertFalse(ThreatMap.sees(observer, target), "the wall blocks each nearer observer");
        }
        Mob lookout = resident(helper, colony, 26);
        helper.assertTrue(ThreatMap.sees(lookout, target), "only the distant lookout has a clear lane");

        var sequence = helper.startSequence();
        for (int tick = 1; tick <= 30; tick++) {
            sequence.thenExecuteAfter(1, () -> {
                int checks = threats.look(level.getServer());
                helper.assertTrue(checks <= 4, "no enemy costs more than four sight checks per attempt");
                if ((level.getGameTime() + target.getId()) % 10 == 0) {
                    helper.assertTrue(checks > 0, "each scheduled round performs sight checks");
                }
            });
            if (tick == 20) {
                sequence.thenExecute(() -> helper.assertTrue(threats.get(lookout, target.getUUID()).isEmpty(),
                    "the first two rounds exhaust their budgets on the eight nearer observers"));
            }
        }
        sequence.thenExecute(() -> helper.assertTrue(threats.get(lookout, target.getUUID()).isPresent(),
            "the third round reaches the distant lookout")).thenSucceed();
    }

    @GameTest(template = "sight_range")
    public static void visibleMovingEnemyAlwaysResolves(GameTestHelper helper) {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var threats = new ThreatMap(colony);
        Mob observer = resident(helper, colony, 2);
        Vec3 start = at(helper, 6, 3);
        var target = place(helper, EntityType.HUSK.create(level), start);
        target.setNoGravity(true);
        target.setGlowingTag(true);
        helper.assertTrue(threats.report(observer, target), "the observer spots the enemy before it moves");

        var sequence = helper.startSequence();
        for (int tick = 1; tick <= 30; tick++) {
            Vec3 position = start.add(tick * .6, 0, 0);
            sequence.thenExecuteAfter(1, () -> {
                target.moveTo(position);
                threats.look(level.getServer());
                helper.assertTrue(threats.get(observer, target.getUUID())
                    .flatMap(spot -> threats.resolve(spot, observer)).orElse(null) == target,
                    "a visible enemy moving six blocks per routine interval stays resolvable every tick");
            });
        }
        sequence.thenSucceed();
    }

    private static Mob resident(GameTestHelper helper, Colony colony, int x) {
        var body = place(helper, PersonBody.RESIDENT.get().create(helper.getLevel()), at(helper, x, 3));
        body.setNoGravity(true);
        colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
        body.joinColony(colony.id());
        return body;
    }

    private static Vec3 at(GameTestHelper helper, int x, int z) {
        return Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(x, 1, z)));
    }

    private static <T extends Mob> T place(GameTestHelper helper, T mob, Vec3 at) {
        mob.setNoAi(true);
        mob.moveTo(at);
        helper.getLevel().addFreshEntity(mob);
        Cleanup.on(helper, mob::discard);
        return mob;
    }
}
