package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.front.api.PastDay;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.internal.Commit;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class FarmBonemealGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(FarmBonemealGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void zeroCapDoesNotFertilize(GameTestHelper helper) {
        check(helper, 0, 0, 0);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void wheatGrowsWithinDailyCap(GameTestHelper helper) {
        check(helper, 3, 0, 3);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void ripeWheatIsNotFertilized(GameTestHelper helper) {
        check(helper, 8, 7, 0);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void failedRollsRetryUntilTheDailyMissLimit(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos ground = helper.absolutePos(new BlockPos(1, 1, 1));
        BonemealBudget budget = new BonemealBudget(() -> { }, new PastDay());
        budget.cap(64);
        try {
            for (int miss = 1; miss < BonemealBudget.MISSES; miss++) {
                budget.record(ground, false, 1);
                helper.assertTrue(budget.canFeed(level, ground), "a stand is fed again after a failed roll");
            }
            budget.record(ground, true, 1);
            for (int miss = 1; miss < BonemealBudget.MISSES; miss++) budget.record(ground, false, 1);
            helper.assertTrue(budget.canFeed(level, ground), "growth resets the run of failed rolls");
            budget.record(ground, false, 1);
            helper.assertTrue(!budget.canFeed(level, ground), "a stand that keeps failing waits for the next day");
        } finally {
            budget.close();
        }
        helper.succeed();
    }

    private static void check(GameTestHelper helper, int cap, int age, int expected) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1));
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (BlockPos at : BlockPos.betweenClosed(origin, origin.offset(5, 0, 4))) {
            level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
        }
        for (int x = 1; x <= 4; x++) {
            BlockPos ground = origin.offset(x, 0, 2);
            cells.add(ground);
            level.setBlockAndUpdate(ground, Blocks.FARMLAND.defaultBlockState());
            level.setBlockAndUpdate(ground.above(), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, age));
        }
        Crop crop = Crop.of(level, origin, ResourceLocation.withDefaultNamespace("wheat")).orElseThrow();
        var zone = FieldChoresGameTests.zone(level, cells);
        PastDay made = new PastDay();
        Field field = new Field(crop, Tillage.Clearing.ALL, WorldPos.of(level, origin), () -> { }, made);
        BonemealBudget budget = new BonemealBudget(() -> { }, made);
        budget.cap(cap);
        var body = PersonBody.RESIDENT.get().create(level);
        SimpleContainer store = new SimpleContainer(1);
        store.setItem(0, new ItemStack(Items.BONE_MEAL, 64));
        TestWorker worker = TestWorker.of(body).within(new Worker.Store(WorldPos.of(level, origin), store));
        try {
            for (int stamp = 1; stamp <= 5; stamp++) {
                field.scan(level, zone, crop, stamp, budget);
                field.settle(stamp);
                List<Grown> goals = new ArrayList<>();
                budget.chores().goals(level, goals);
                List<Node> nodes = goals.stream().flatMap(goal -> goal.nodes().stream()).toList();
                long planned = nodes.stream().flatMap(node -> node.spec().needs().stream())
                    .mapToLong(need -> need.count()).sum();
                helper.assertTrue(planned <= cap - budget.used(level), "plans respect daily allowance");
                for (Node node : nodes) {
                    helper.assertTrue(node.planned(level).isEmpty(), "fertilizing can be planned");
                    helper.assertTrue(Commit.run(level, node, worker) instanceof Outcome.Done, "fertilizing succeeds");
                    node.ended(level, new io.github.izakyl.folkways.core.work.api.Ending.Done());
                }
            }
            helper.assertValueEqual(64 - store.getItem(0).getCount(), expected, "bone meal consumed");
            helper.assertValueEqual(budget.used(level), expected, "bone meal recorded");
            long grown = cells.stream().filter(ground -> level.getBlockState(ground.above())
                .getValue(CropBlock.AGE) > age).count();
            helper.assertValueEqual(grown, (long) expected, "separate stands grew");
        } finally {
            budget.close();
            field.close();
            body.mob().discard();
        }
        helper.succeed();
    }
}
