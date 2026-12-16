package io.github.izakyl.folkways.core.colony.internal;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.testing.PerfBudget;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import io.github.izakyl.folkways.vanilla.fishing.FishingContent;
import io.github.izakyl.folkways.vanilla.compost.CompostContent;
import io.github.izakyl.folkways.vanilla.damagecontrol.DamageControlContent;
import io.github.izakyl.folkways.vanilla.groundwork.GroundworkContent;
import io.github.izakyl.folkways.vanilla.pasture.PastureContent;
import io.github.izakyl.folkways.vanilla.patrol.PatrolStaffing;
import io.github.izakyl.folkways.vanilla.patrol.SentryPosts;
import io.github.izakyl.folkways.vanilla.supply.SupplyContent;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

public final class IdleColonyCostFixture {
    private IdleColonyCostFixture() {
    }

    public static void measure(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = (ColonyWorks) Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        for (int x = 1; x <= 3; x++) {
            var floor = new BlockPos(x, 0, 1);
            helper.setBlock(floor, Blocks.STONE);
            var body = PersonBody.RESIDENT.get().create(level);
            var at = helper.absolutePos(floor.above());
            body.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            level.addFreshEntity(body);
            colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
            body.joinColony(colony.id());
            Cleanup.on(helper, body::discard);
        }
        var farm = new BlockPos(1, 0, 3);
        helper.setBlock(farm, Blocks.FARMLAND);
        colony.hold(FarmingContent.PLOT, new Claimed.Area(Set.of(WorldPos.of(level, helper.absolutePos(farm)))))
            .orElseThrow();
        var unused = List.of(FishingContent.ID, PastureContent.ID, GroundworkContent.ID,
            WaresContent.ID, CompostContent.ID, SupplyContent.ID, DamageControlContent.ID,
            PatrolStaffing.ID, SentryPosts.ID);
        List<Long> baseline = new ArrayList<>();
        List<Long> samples = new ArrayList<>();
        // Measure the same colony with the old, ungated dispatch first and then with activation enabled.
        helper.runAfterDelay(40, () -> colony.measurePulses(baseline::add, true));
        helper.runAfterDelay(240, () -> {
            report(helper, "ungated", baseline, colony);
            unused.forEach(owner -> helper.assertValueEqual(colony.scopeTicks(owner), (long) baseline.size(),
                owner + " ticked in the ungated baseline"));
            colony.measurePulses(samples::add, false);
        });
        helper.runAfterDelay(440, () -> {
            report(helper, "gated", samples, colony);
            unused.forEach(owner -> helper.assertValueEqual(colony.scopeTicks(owner), 0L,
                owner + " must not tick with only a farm"));
            helper.assertValueEqual(colony.scopeTicks(FarmingContent.ID), (long) samples.size(), "farm ticks");
            var water = new BlockPos(3, 0, 3);
            helper.setBlock(water, Blocks.WATER);
            var fishery = colony.hold(FishingContent.FISHERY,
                new Claimed.Area(Set.of(WorldPos.of(level, helper.absolutePos(water))))).orElseThrow().id();
            helper.runAfterDelay(10, () -> {
                helper.assertTrue(colony.scopeTicks(FishingContent.ID) > 0, "fishery activates fishing");
                long activeTicks = colony.scopeTicks(FishingContent.ID);
                colony.release(fishery, ClaimRelease.LET_GO);
                helper.runAfterDelay(10, () -> {
                    helper.assertValueEqual(colony.scopeTicks(FishingContent.ID), activeTicks,
                        "releasing the last fishery deactivates fishing");
                    var second = colony.hold(FishingContent.FISHERY,
                        new Claimed.Area(Set.of(WorldPos.of(level, helper.absolutePos(water))))).orElseThrow().id();
                    helper.runAfterDelay(10, () -> {
                        helper.assertTrue(colony.scopeTicks(FishingContent.ID) > activeTicks,
                            "fishing reactivates with a fresh scope");
                        colony.release(second, ClaimRelease.LET_GO);
                        helper.succeed();
                    });
                });
            });
        });
    }

    private static void report(GameTestHelper helper, String mode, List<Long> samples, ColonyWorks colony) {
        var sorted = samples.stream().sorted().toList();
        helper.assertValueEqual(sorted.size(), 200, "measured pulses");
        double mean = sorted.stream().mapToLong(Long::longValue).average().orElseThrow();
        long p95 = sorted.get((int) Math.ceil(sorted.size() * 0.95) - 1);
        long max = sorted.getLast();
        System.out.println("IdleColonyCost " + mode + ": " + sorted.size() + " samples, "
            + PerfBudget.timing(mean, p95, max) + ", farm=" + colony.scopeTicks(FarmingContent.ID)
            + ", fishing=" + colony.scopeTicks(FishingContent.ID));
        if (mode.equals("gated")) {
            PerfBudget.check(helper, "IdleColonyCost", mean, p95, max, 20_000_000, 40_000_000);
        }
    }
}
