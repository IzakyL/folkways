package io.github.izakyl.folkways.vanilla.combat;

import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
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
public final class NearbyThreatsGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(NearbyThreatsGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void adjacentObserversShareCandidatesUntilExpiry(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 near = at(helper, 5, 5);
        var zombie = place(helper, EntityType.ZOMBIE.create(level), near);
        AABB small = AABB.ofSize(near, 12, 12, 12);
        var local = NearbyThreats.candidates(level, small);
        helper.assertTrue(local.contains(zombie), "the local scan includes nearby monsters");
        helper.assertTrue(NearbyThreats.candidates(level, small.move(0, 0.2, 0).inflate(11)) == local,
            "a resident danger check shares a local safety scan");
        var wide = NearbyThreats.candidates(level, small.inflate(60));
        helper.assertTrue(wide != local && NearbyThreats.candidates(level, small) == wide,
            "a sentry can expand coverage for subsequent residents");
        NearbyThreats.find(level, small, mob -> true).clear();
        helper.assertTrue(NearbyThreats.any(level, small, mob -> mob == zombie),
            "callers can sort or discard their own results without altering the cache");
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(NearbyThreats.candidates(level, small) != wide, "the shared scan expires");
            helper.succeed();
        });
    }

    @GameTest(template = "sight_range")
    public static void movementAndMembershipChangesReachWarmQueriesImmediately(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 near = at(helper, 2, 2);
        Vec3 far = at(helper, 60, 2);
        AABB box = AABB.ofSize(near, 4, 4, 4);
        place(helper, EntityType.COW.create(level), near);
        var zombie = place(helper, EntityType.ZOMBIE.create(level), far);
        helper.assertFalse(NearbyThreats.any(level, box, mob -> true), "a cow alone is not a potential threat");

        zombie.moveTo(near);
        helper.assertValueEqual(NearbyThreats.find(level, box, mob -> true), List.of(zombie),
            "an enemy crossing sections enters a previously empty search in the same tick");
        zombie.moveTo(near.add(2.1, 0, 0));
        helper.assertTrue(NearbyThreats.any(level, box, mob -> mob == zombie),
            "a mob whose bounds overlap counts even with its center outside");
        zombie.moveTo(near.add(2.9, 0, 0));
        helper.assertFalse(NearbyThreats.any(level, box, mob -> true), "the search respects the exact bounds");
        zombie.moveTo(far);

        var husk = place(helper, EntityType.HUSK.create(level), near);
        helper.assertValueEqual(NearbyThreats.find(level, box, mob -> true), List.of(husk),
            "a newly added mob replaces the one that left the area");
        husk.discard();
        helper.assertFalse(NearbyThreats.any(level, box, mob -> true), "discarded mobs leave immediately");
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
        helper.assertFalse(NearbyThreats.any(level, bounds, mob -> Threats.hostile(mob, first)),
            "the enderman begins neutral");
        target.setTarget(first);
        helper.assertTrue(NearbyThreats.any(level, bounds, mob -> Threats.hostile(mob, first)),
            "new aggression takes effect even on a repeated query");
        helper.assertFalse(NearbyThreats.any(level, bounds, mob -> Threats.hostile(mob, second)),
            "a different observer is still safe");

        helper.setBlock(new BlockPos(6, 2, 4), Blocks.STONE);
        helper.setBlock(new BlockPos(6, 3, 4), Blocks.STONE);
        helper.assertTrue(NearbyThreats.find(level, bounds, mob -> SpottedTargets.sees(second, mob)).contains(target),
            "the second observer sees down the open lane");
        helper.assertFalse(NearbyThreats.any(level, bounds, mob -> SpottedTargets.sees(first, mob)),
            "a nearby observer cannot see through the wall");
        helper.succeed();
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
