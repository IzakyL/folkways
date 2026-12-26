package io.github.izakyl.folkways.vanilla.cookery.pot;

import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.PotBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.StockpotBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.registry.FoodBiteRegistry;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.api.ponder.PonderScenery;
import io.github.izakyl.folkways.vanilla.cookery.CookeryRecipes;
import io.github.izakyl.folkways.vanilla.cookery.stove.HeatScene;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

public final class CookingPotsScene {
    private CookingPotsScene() { }

    public static void program(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("cookery_pots", "Cooking pots");
        PonderScenery.openWorld(scene, util, 9);
        PonderScenery.grassGround(scene, util, 9);
        BlockPos pot = util.grid().at(2, 2, 2);
        BlockPos stockpot = util.grid().at(6, 2, 2);
        BlockPos store = util.grid().at(4, 1, 6);
        scene.world().setBlock(pot.below(), HeatScene.litStove(), false);
        scene.world().setBlock(stockpot.below(), HeatScene.litStove(), false);
        scene.world().setBlock(pot, CookeryRecipes.value(ModBlocks.POT).defaultBlockState().setValue(PotBlock.FACING, Direction.SOUTH), false);
        scene.world().setBlock(stockpot, CookeryRecipes.value(ModBlocks.STOCKPOT).defaultBlockState(), false);
        scene.world().setBlock(store, Blocks.CHEST.defaultBlockState(), false);
        scene.world().showSection(util.select().fromTo(0, 0, 0, 8, 3, 8), Direction.DOWN);
        scene.idle(15);
        ItemStack book = PonderScenery.book(Shape.Gesture.POINT);

        scene.overlay().showControls(util.vector().topOf(pot), Pointing.DOWN, 60).leftClick().withItem(book);
        scene.overlay().showText(95).text("Take in each heated pot. Keep the stir-fry pot's handle side accessible. Your food stays untouched.")
            .pointAt(util.vector().topOf(pot)).placeNearTarget().attachKeyFrame();
        scene.idle(105);
        var resident = PonderScenery.body(scene, PersonBody.RESIDENT.get(), util.vector().topOf(4, 0, 4), 180);
        resident.walkTo(scene, util.vector().topOf(2, 0, 3));
        resident.lookAt(scene, util.vector().centerOf(pot));
        resident.hold(scene, new ItemStack(CookeryRecipes.value(ModItems.OIL)));
        scene.world().modifyBlock(pot, state -> state.setValue(PotBlock.HAS_OIL, true).setValue(PotBlock.SHOW_OIL, true), false);
        scene.idle(20);
        resident.hold(scene, new ItemStack(Items.BEEF, 3));
        scene.overlay().showText(95).text("Stir-frying starts only with all ingredients, one oil and any required bowls.")
            .pointAt(util.vector().topOf(pot)).placeNearTarget().attachKeyFrame();
        scene.idle(105);
        resident.hold(scene, new ItemStack(CookeryRecipes.value(ModItems.KITCHEN_SHOVEL)));
        for (int stir = 0; stir < 3; stir++) scene.idle(20);
        scene.overlay().showText(95).text("Stirring borrows a kitchen shovel. Serving waits for all required bowls; other dishes use the shovel.")
            .pointAt(util.vector().topOf(pot)).placeNearTarget().attachKeyFrame();
        scene.idle(105);
        resident.hold(scene, new ItemStack(Items.COOKED_BEEF, 3));
        scene.world().modifyBlock(pot, state -> state.setValue(PotBlock.HAS_OIL, false).setValue(PotBlock.SHOW_OIL, false), false);
        scene.idle(30);
        resident.hold(scene, FoodBiteRegistry.getItem(FoodBiteRegistry.DARK_CUISINE).getDefaultInstance());
        scene.overlay().showOutline(PonderPalette.RED, pot, util.select().position(pot), 100);
        scene.overlay().showText(110).text("Stir-fry burns after 40 seconds, becomes charcoal 20 seconds later. Ingredients aren't refunded.")
            .pointAt(util.vector().topOf(pot)).placeNearTarget().attachKeyFrame();
        scene.idle(120);
        resident.hold(scene, ItemStack.EMPTY);
        resident.walkTo(scene, util.vector().topOf(6, 0, 3));
        resident.lookAt(scene, util.vector().centerOf(stockpot));
        resident.hold(scene, new ItemStack(Items.WATER_BUCKET));
        scene.idle(20);
        resident.hold(scene, new ItemStack(CookeryRecipes.value(ModItems.RICE_SEED), 3));
        scene.idle(20);
        resident.hold(scene, new ItemStack(CookeryRecipes.value(ModItems.STOCKPOT_LID)));
        scene.world().modifyBlock(stockpot, state -> state.setValue(StockpotBlock.HAS_LID, true), false);
        scene.overlay().showText(95).text("Stockpots check soup base, ingredients, lid and bowls first. Cooking needs heat and a closed lid.")
            .pointAt(util.vector().topOf(stockpot)).placeNearTarget().attachKeyFrame();
        scene.idle(105);
        resident.hold(scene, new ItemStack(Items.BOWL, 3));
        scene.world().modifyBlock(stockpot, state -> state.setValue(StockpotBlock.HAS_LID, false), false);
        scene.idle(20);
        resident.hold(scene, new ItemStack(CookeryRecipes.value(ModItems.COOKED_RICE), 3));
        scene.overlay().showText(100).text("One bowl per portion: three rice portions need three bowls. Empty before restarting.")
            .pointAt(util.vector().topOf(stockpot)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        resident.walkTo(scene, util.vector().topOf(4, 0, 5));
        resident.hold(scene, ItemStack.EMPTY);
        scene.overlay().showText(100).text("Cookery recipe matching and flexible dish quality stay unchanged. Canceling or reloading recovers batches without extra ingredients.")
            .pointAt(util.vector().topOf(store)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        resident.walkTo(scene, util.vector().topOf(2, 0, 3));
        resident.lookAt(scene, util.vector().centerOf(pot));
        resident.hold(scene, FoodBiteRegistry.getItem(FoodBiteRegistry.SUSPICIOUS_STIR_FRY).getDefaultInstance());
        scene.overlay().showOutline(PonderPalette.RED, pot, util.select().position(pot), 150);
        scene.overlay().showText(150).text("Only Suspicious Stir-Fry and Dark Cuisine orders use unmatched ingredients; only Dark Cuisine waits for burning. Burnt food cannot fill normal orders.")
            .pointAt(util.vector().topOf(pot)).placeNearTarget().attachKeyFrame();
        scene.idle(80);
        resident.hold(scene, FoodBiteRegistry.getItem(FoodBiteRegistry.DARK_CUISINE).getDefaultInstance());
        scene.idle(80);
        scene.markAsFinished();
    }
}
