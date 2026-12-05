package io.github.izakyl.folkways.vanilla.person.living;

import com.github.ysbbbbbb.kaleidoscopecookery.block.decoration.ChairBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.block.food.FoodBiteBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.work.api.WorkExertion;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class CookerySharedTableGameTests {
    @SubscribeEvent public static void register(RegisterGameTestsEvent event) { event.register(CookerySharedTableGameTests.class); }

    private static FoodBiteBlock dish() {
        return (FoodBiteBlock) BuiltInRegistries.BLOCK.get(
            ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", "dongpo_pork"));
    }

    private static BlockState chair() {
        return ModBlocks.CHAIR_OAK.get().defaultBlockState().setValue(ChairBlock.FACING, Direction.NORTH);
    }

    private static List<BlockPos> extend(DiningSchedulingGameTests.Rig rig) {
        var front = ColonyFront.of(rig.colony);
        var zone = front.zonesIn(rig.level).stream().filter(z -> z.delegation().equals(LivingContent.DINING))
            .findFirst().orElseThrow();
        BlockPos middle = rig.table.east();
        BlockPos end = rig.table.east(2);
        rig.level.setBlockAndUpdate(middle, ModBlocks.TABLE_OAK.get().defaultBlockState());
        rig.level.setBlockAndUpdate(end, ModBlocks.TABLE_OAK.get().defaultBlockState());
        rig.level.setBlockAndUpdate(end.south(), chair());
        front.erase(zone.id());
        front.addZone(rig.level, LivingContent.DINING, Set.of(rig.table, middle, end, rig.chair, end.south()),
            zone.settings()).orElseThrow();
        return List.of(rig.table, middle, end);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1400)
    public static void endChairEatsDishFromMiddleOfThreeTables(GameTestHelper helper) {
        FoodBiteBlock dish = dish();
        var rig = new DiningSchedulingGameTests.Rig(helper, ModBlocks.TABLE_OAK.get().defaultBlockState(),
            chair(), new ItemStack(dish));
        var tops = extend(rig);
        BlockPos middle = tops.get(1).above();
        rig.source.clearContent();
        rig.source.setChanged();
        rig.level.setBlockAndUpdate(middle, dish.defaultBlockState());
        rig.person.setPos(Vec3.atBottomCenterOf(rig.chair.south()));
        rig.hungry();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(rig.person.isPassenger()
                && rig.person.leisureMotion().equals("dining"), "the end chair must share the middle dish: " + rig.status()))
            .thenExecute(() -> helper.assertValueEqual(rig.person.getVehicle().blockPosition(), rig.chair,
                "the diner selects the nearby end chair"))
            .thenWaitUntil(() -> helper.assertTrue(rig.level.getBlockState(middle).getValue(dish.getBites()) == 1,
                "the actual scheduler eats a bite from the middle table: " + rig.status()))
            .thenExecute(() -> {
                helper.assertTrue(rig.living.foodLevelOf(rig.person.getUUID()).orElseThrow() > rig.foodBefore,
                    "the middle serving nourishes the end diner");
                helper.assertTrue(rig.level.getBlockState(tops.getFirst().above()).isAir(), "no food is copied to the end");
                rig.close();
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1400)
    public static void hungryDinersSetTwoDishesAndEatTogether(GameTestHelper helper) {
        FoodBiteBlock dish = dish();
        var rig = new DiningSchedulingGameTests.Rig(helper, ModBlocks.TABLE_OAK.get().defaultBlockState(),
            chair(), new ItemStack(dish));
        var tops = extend(rig);
        rig.source.setItem(1, new ItemStack(dish));
        rig.source.setChanged();
        var second = PersonBody.RESIDENT.get().create(rig.level);
        second.moveTo(Vec3.atBottomCenterOf(rig.chair.south()));
        rig.level.addFreshEntity(second);
        rig.colony.hold(PersonContent.ID, Claimed.Entity.of(second)).orElseThrow();
        rig.hungry();
        double appetite = second.effects().value(Stats.APPETITE);
        WorkExertion.performed(second, 2000 / (appetite > 0 ? appetite : 1), 0, 0);
        int secondBefore = rig.living.foodLevelOf(second.getUUID()).orElseThrow();
        helper.runAtTickTime(1390, second::discard);
        helper.startSequence()
            .thenWaitUntil(() -> {
                helper.assertTrue(helper.getTick() < 700, "both diners should be eating together promptly");
                helper.assertTrue(rig.person.isPassenger() && second.isPassenger()
                    && rig.person.leisureMotion().equals("dining") && second.leisureMotion().equals("dining"),
                    "both residents must be eating at once: " + rig.status() + "; second=" + second.doing());
            })
            .thenExecute(() -> {
                helper.assertTrue(rig.person.getVehicle() != second.getVehicle(), "each diner owns a different chair");
                helper.assertValueEqual(tops.stream().filter(top -> rig.level.getBlockState(top.above()).is(dish)).count(),
                    2L, "two real dishes were placed on distinct cells");
                helper.assertValueEqual(rig.sourceCount(), 0, "both supplied dishes left the larder");
            })
            .thenWaitUntil(() -> helper.assertTrue(rig.living.foodLevelOf(rig.person.getUUID()).orElseThrow() > rig.foodBefore
                && rig.living.foodLevelOf(second.getUUID()).orElseThrow() > secondBefore,
                "both diners finish eating and receive nourishment"))
            .thenExecute(() -> {
                for (var diner : List.of(rig.person, second)) {
                    helper.assertFalse(diner.getMainHandItem().is(dish.asItem()), "no delivered dish is left in hand");
                    helper.assertTrue(rig.living.mood(diner.getUUID()).since(Mood.Kind.DINED) >= rig.hungryAt,
                        "both residents really dined");
                }
                second.discard();
                rig.close();
            }).thenSucceed();
    }
}
