package io.github.izakyl.folkways.vanilla.person.living;

import com.github.ysbbbbbb.kaleidoscopecookery.block.food.FoodBiteBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import io.github.izakyl.folkways.core.work.api.Outcome;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class CookeryTableDishesGameTests {
    @SubscribeEvent public static void register(RegisterGameTestsEvent event) { event.register(CookeryTableDishesGameTests.class); }

    private static FoodBiteBlock dish() {
        return (FoodBiteBlock) BuiltInRegistries.BLOCK.get(
            ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", "dongpo_pork"));
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1400)
    public static void realSchedulerPlacesAndEatsNativeDishOnTable(GameTestHelper helper) {
        FoodBiteBlock dish = dish();
        var rig = new DiningSchedulingGameTests.Rig(helper, ModBlocks.TABLE_OAK.get().defaultBlockState(),
            ModBlocks.CHAIR_OAK.get().defaultBlockState(), new ItemStack(dish));
        var display = DiningTables.inventory(rig.level, rig.table).orElseThrow();
        var top = rig.table.above();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(rig.level.getBlockState(top).is(dish),
                "the actual scheduler must deliver a placed dish: " + rig.status()))
            .thenExecute(() -> {
                helper.assertTrue(display.isEmpty(), "the dish is not duplicated in native display slots");
                helper.assertValueEqual(rig.sourceCount(), 0, "the dish came from real colony stock");
                helper.assertValueEqual(rig.level.getBlockState(top).getValue(FoodBiteBlock.FACING), Direction.SOUTH,
                    "the dish faces the chair");
                helper.assertValueEqual(rig.level.getBlockState(top).getValue(dish.getBites()), 0, "a full dish is delivered");
                rig.hungry();
            })
            .thenWaitUntil(() -> helper.assertTrue(rig.level.getBlockState(top).is(dish)
                && rig.level.getBlockState(top).getValue(dish.getBites()) > 0,
                "the hungry resident takes a native bite: " + rig.status()))
            .thenExecute(() -> {
                helper.assertValueEqual(rig.level.getBlockState(top).getValue(dish.getBites()), 1,
                    "exactly one bite was eaten, leaving the remaining dish");
                helper.assertTrue(rig.living.foodLevelOf(rig.person.getUUID()).orElseThrow() > rig.foodBefore,
                    "the bite nourishes the resident");
                helper.assertTrue(rig.mountedTicks > 0, "the resident used the native chair");
                helper.assertTrue(display.isEmpty(), "eating the block does not use the slots");
                rig.close();
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void itemOnlyFoodAndBlockedDishUseDisplaySlots(GameTestHelper helper) {
        try (var f = new DiningGameTests.Fixture(helper, ModBlocks.TABLE_OAK.get().defaultBlockState())) {
            f.zone(Items.MUSHROOM_STEW);
            f.worker.supplied = java.util.List.of(new ItemStack(Items.MUSHROOM_STEW));
            helper.assertTrue(f.goals().getFirst().commit(f.level, f.worker) instanceof Outcome.Done,
                "item-only food is delivered");
            helper.assertTrue(f.display.getItem(0).is(Items.MUSHROOM_STEW), "soup remains in its native display slot");
            helper.assertTrue(f.level.getBlockState(f.at.above()).isAir(), "soup creates no block");
            f.display.clearContent();
            f.zone(dish().asItem());
            f.level.setBlockAndUpdate(f.at.above(), Blocks.STONE.defaultBlockState());
            f.worker.supplied = java.util.List.of(new ItemStack(dish()));
            helper.assertTrue(f.goals().getFirst().commit(f.level, f.worker) instanceof Outcome.Done,
                "a blocked tabletop still accepts a dish in its slots");
            helper.assertTrue(f.display.getItem(0).is(dish().asItem()), "the dish falls back to its native display slot");
            helper.assertTrue(f.level.getBlockState(f.at.above()).is(Blocks.STONE), "the obstruction is not replaced");
        }
        helper.succeed();
    }
}
