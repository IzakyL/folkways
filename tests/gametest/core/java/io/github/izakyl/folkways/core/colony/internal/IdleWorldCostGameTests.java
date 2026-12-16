package io.github.izakyl.folkways.core.colony.internal;

import com.mojang.logging.LogUtils;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.testing.PerfBudget;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.RegionalHookMetrics;
import java.util.Arrays;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IdleWorldCostGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(IdleWorldCostGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200,
        batch = "idle_world_cost")
    public static void idleWorld(GameTestHelper helper) {
        var level = helper.getLevel();
        var structure = helper.getBounds();
        var bounds = BoundingBox.fromCorners(BlockPos.containing(structure.minX, structure.minY, structure.minZ),
            BlockPos.containing(structure.maxX - 1, structure.maxY - 1, structure.maxZ - 1));
        var shape = BlockWatch.Shape.box(bounds);
        helper.assertTrue(ColonyRegistry.get(level.getServer()).colonies().stream()
            .flatMap(colony -> colony.claims().all().stream())
            .flatMap(claim -> claim.what().cells().stream())
            .noneMatch(at -> at.in(level.dimension()) && bounds.isInside(at.cell())),
            "no colony claims in the idle region");
        helper.assertFalse(BlockWatch.watched(level, shape), "no watches in the idle region");
        for (int i = 0; i < 40; i++) {
            var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(1 + i % 8 * 2, 2, 1 + i / 8 * 2));
            zombie.setCanPickUpLoot(true);
            zombie.setPersistenceRequired();
            zombie.setInvulnerable(true);
            Cleanup.on(helper, zombie::discard);
        }
        for (int i = 0; i < 4; i++) {
            int x = 2 + i * 3;
            helper.setBlock(x, 1, 12, Blocks.CHEST);
            helper.setBlock(x, 2, 12, Blocks.HOPPER);
            helper.setBlock(x, 3, 12, Blocks.CHEST);
            var hopper = (HopperBlockEntity) level.getBlockEntity(helper.absolutePos(new BlockPos(x, 2, 12)));
            hopper.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        }
        helper.setBlock(1, 5, 14, Blocks.WATER);
        helper.setBlock(5, 5, 14, Blocks.LAVA);
        helper.setBlock(9, 1, 14, Blocks.NETHERRACK);
        helper.setBlock(9, 2, 14, Blocks.FIRE);
        helper.setBlock(13, 5, 14, Blocks.SAND);
        helper.runAtTickTime(40, () -> {
            var metrics = RegionalHookMetrics.start(level, bounds);
            Cleanup.on(helper, metrics::close);
            long watchLookups = BlockWatch.lookupAttempts();
            long appends = BlockWatch.logAppends();
            helper.runAtTickTime(140, () -> {
                long[] times = level.getServer().getTickTimesNanos().clone();
                Arrays.sort(times);
                double mean = Arrays.stream(times).average().orElseThrow();
                long p95 = times[94];
                long max = times[99];
                long marked = metrics.marks();
                long lookedUp = metrics.colonyLookups();
                long subscribed = metrics.subscriptions();
                long indexed = BlockWatch.lookupAttempts() - watchLookups;
                long logged = BlockWatch.logAppends() - appends;
                LogUtils.getLogger().info("IdleWorldCost: {}; regional mark attempts {}; colony lookups {}; subscriptions {}; global watch lookups {}; log appends {}",
                    PerfBudget.timing(mean, p95, max), marked, lookedUp, subscribed, indexed, logged);
                helper.assertTrue(subscribed == 0, "no BlockWatch subscriptions in the idle region");
                helper.assertFalse(BlockWatch.watched(level, shape), "the idle region remains unwatched");
                PerfBudget.check(helper, "IdleWorldCost", mean, p95, max, 50_000_000, 100_000_000);
                helper.assertTrue(marked == 0, "no cause marks without an interested region");
                helper.assertTrue(lookedUp == 0, "no colony lookup for untracked block entity writes");

                BlockPos inside = helper.absolutePos(new BlockPos(2, 4, 2));
                BlockPos outside = inside.east();
                Runnable first = ChangeCauses.interest(level, Set.of(inside));
                Runnable second = ChangeCauses.interest(level, Set.of(inside));
                try {
                    first.run();
                    ChangeCauses.environmental(level, inside);
                    ChangeCauses.changed(level, inside);
                    ChangeCauses.environmental(level, outside);
                    ChangeCauses.changed(level, outside);
                    helper.assertValueEqual(ChangeCauses.cause(level, inside), ChangeCauses.Cause.ENVIRONMENT,
                        "closing an overlapping interest preserves the other");
                    helper.assertFalse(ChangeCauses.observed(level, outside), "a nearby unregistered cell stays idle");
                    helper.assertValueEqual(metrics.subscriptions(), 2L, "regional subscription measurement is active");
                    helper.assertTrue(metrics.marks() > 0, "regional cause measurement is active");
                } finally {
                    first.run();
                    second.run();
                }
                long after = metrics.marks();
                ChangeCauses.changed(level, inside);
                helper.assertTrue(metrics.marks() == after, "the last handle releases the cell");
                helper.succeed();
            });
        });
    }
}
