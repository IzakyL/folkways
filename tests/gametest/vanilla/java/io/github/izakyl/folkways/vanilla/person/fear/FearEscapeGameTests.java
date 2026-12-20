package io.github.izakyl.folkways.vanilla.person.fear;

import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.combat.SpottedTargets;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class FearEscapeGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(FearEscapeGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void onlyAColonyReportTriggersFlightBeforeAnAttack(GameTestHelper helper) {
        floor(helper);
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var body = PersonBody.RESIDENT.get().create(level);
        var scout = PersonBody.RESIDENT.get().create(level);
        var zombie = EntityType.ZOMBIE.create(level);
        settle(helper, colony, body, new BlockPos(10, 1, 10));
        settle(helper, colony, scout, new BlockPos(14, 1, 13));
        place(helper, zombie, new BlockPos(14, 1, 10));
        zombie.setGlowingTag(true);
        body.getRandom().setSeed(42L);
        var fear = new FearPresence();
        var worker = TestWorker.of(body);
        var view = colony.view(level);
        var spots = SpottedTargets.of(colony);
        var sentry = TestWorker.of(scout);
        Cleanup.on(helper, () -> {
            body.discard();
            scout.discard();
            zombie.discard();
            colony.raze();
        });
        long start = level.getGameTime();
        helper.onEachTick(() -> {
            long elapsed = level.getGameTime() - start;
            if (elapsed == 11) {
                helper.assertTrue(SpottedTargets.sees(body, zombie), "the worker had an unobstructed view");
                helper.assertTrue(spots.targets(body).isEmpty(), "the worker did not publish a personal sighting");
                helper.setBlock(new BlockPos(12, 1, 10), Blocks.STONE);
                helper.setBlock(new BlockPos(12, 2, 10), Blocks.STONE);
                helper.assertFalse(SpottedTargets.sees(body, zombie), "the wall now blocks the worker's view");
                var profiles = EquipmentProfiles.of(colony);
                profiles.assign(List.of(scout.id()), Optional.of(profiles.create("Scout").id()));
                helper.assertTrue(spots.report(scout, zombie), "a scout on the other side reports the zombie");
                helper.assertTrue(spots.nearest(body, 3).isEmpty(), "a report outside the requested radius is ignored");
            }
            if (elapsed >= 11) {
                helper.assertTrue(fear.urges(colony, sentry, view).isEmpty(), "the scout stands ground after reporting");
            }
            var urges = fear.urges(colony, worker, view);
            if (elapsed <= 10) {
                helper.assertTrue(urges.isEmpty(), "an unreported visible zombie does not cause flight");
            } else if (elapsed == 20) {
                helper.assertTrue(zombie.getTarget() == null && body.getLastDamageSource() == null,
                    "the zombie has neither targeted nor hurt the resident");
                helper.assertFalse(urges.isEmpty(), "the worker reacts to the scout's report through the wall");
                var to = urges.getFirst().take().get().spec().site().cell();
                helper.assertTrue(to.getX() < body.blockPosition().getX(), "the worker flees the reported position");
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aDirectAttackNeedsNoReportOrSightCheck(GameTestHelper helper) {
        floor(helper);
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var body = PersonBody.RESIDENT.get().create(level);
        var zombie = EntityType.ZOMBIE.create(level);
        place(helper, body, new BlockPos(10, 1, 10));
        place(helper, zombie, new BlockPos(13, 1, 10));
        helper.setBlock(new BlockPos(12, 1, 10), Blocks.STONE);
        helper.setBlock(new BlockPos(12, 2, 10), Blocks.STONE);
        zombie.setTarget(body);
        body.hurt(level.damageSources().mobAttack(zombie), 1);
        body.getRandom().setSeed(42L);
        try {
            helper.assertFalse(body.hasLineOfSight(zombie), "the wall hides the attacker");
            var urges = new FearPresence().urges(colony, TestWorker.of(body), colony.view(level));
            helper.assertFalse(urges.isEmpty(), "direct damage still triggers immediate flight");
        } finally {
            body.discard();
            zombie.discard();
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void escapeFavorsTheSideWithColonyFacilitiesAndResidents(GameTestHelper helper) {
        floor(helper);
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var body = PersonBody.RESIDENT.get().create(level);
        var zombie = EntityType.ZOMBIE.create(level);
        var first = PersonBody.RESIDENT.get().create(level);
        var second = PersonBody.RESIDENT.get().create(level);
        place(helper, body, new BlockPos(10, 1, 10));
        place(helper, zombie, new BlockPos(13, 1, 10));
        zombie.setTarget(body);
        body.hurt(level.damageSources().mobAttack(zombie), 1);
        try {
            for (int side : new int[] {-1, 1}) {
                var probe = helper.absolutePos(new BlockPos(4, 1, 10 + 5 * side));
                var path = body.getNavigation().createPath(probe, 0);
                helper.assertTrue(path != null && path.canReach(), "both escape directions are walkable");
            }
            // Move the same colony support between the two sides while holding the random sample constant.
            for (int side : new int[] {-1, 1}) {
                BlockPos store = new BlockPos(5, 1, 10 + 5 * side);
                helper.setBlock(store, Blocks.CHEST);
                var claim = colony.hold(WaresContent.STORE,
                    new Claimed.Block(WorldPos.of(level, helper.absolutePos(store)))).orElseThrow();
                settle(helper, colony, first, new BlockPos(4, 1, 10 + 5 * side));
                settle(helper, colony, second, new BlockPos(6, 1, 10 + 6 * side));
                body.getRandom().setSeed(42L);
                var urges = new FearPresence().urges(colony, TestWorker.of(body), colony.view(level));
                helper.assertFalse(urges.isEmpty(), "the zombie attack triggers flight");
                BlockPos to = urges.getFirst().take().get().spec().site().cell();
                Vec3 destination = Vec3.atBottomCenterOf(to);
                Vec3 towardSupport = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(10, 1, store.getZ())))
                    .subtract(body.position());
                helper.assertTrue(destination.subtract(body.position()).dot(towardSupport) > 0,
                    "expected escape toward colony support on side " + side + ", got " + to);
                helper.assertTrue(destination.distanceToSqr(zombie.position()) > body.distanceToSqr(zombie),
                    "the chosen destination increases separation from the zombie");
                colony.release(claim.id(), ClaimRelease.LET_GO);
                helper.setBlock(store, Blocks.AIR);
            }
        } finally {
            body.discard();
            zombie.discard();
            first.discard();
            second.discard();
            colony.raze();
        }
        helper.succeed();
    }

    private static void settle(GameTestHelper helper, Colony colony, ResidentEntity resident, BlockPos at) {
        if (colony.claimOf(resident.getUUID()).isEmpty()) {
            place(helper, resident, at);
            colony.hold(PersonContent.ID, Claimed.Entity.of(resident)).orElseThrow();
            resident.joinColony(colony.id());
            colony.entered(resident);
        } else {
            resident.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(at)));
        }
    }

    private static void place(GameTestHelper helper, Mob mob, BlockPos at) {
        mob.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(at)));
        mob.setNoAi(true);
        mob.setOnGround(true);
        helper.getLevel().addFreshEntity(mob);
    }

    private static void floor(GameTestHelper helper) {
        for (int x = 0; x < 22; x++) {
            for (int z = 0; z < 22; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }
}
