package io.github.izakyl.folkways.vanilla.cookery.teapot;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.registry.TeacupRegistry;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.api.ponder.PonderScenery;
import io.github.izakyl.folkways.vanilla.cookery.stove.HeatScene;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class TeaScene {
    private TeaScene() { }
    public static void program(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("cookery_teapot", "Brewing tea");
        PonderScenery.openWorld(scene, util, 7); PonderScenery.grassGround(scene, util, 7);
        BlockPos pot = util.grid().at(3, 2, 3); BlockPos cup = pot.east(); BlockPos store = util.grid().at(1, 1, 1);
        scene.world().setBlock(pot.below(), HeatScene.litStove(), false);
        scene.world().setBlock(pot, ModBlocks.TEAPOT.get().defaultBlockState(), false);
        scene.world().setBlock(cup.below(), Blocks.SMOOTH_STONE.defaultBlockState(), false);
        scene.world().setBlock(store, Blocks.CHEST.defaultBlockState(), false);
        scene.world().showSection(util.select().fromTo(0, 0, 0, 6, 3, 6), Direction.DOWN); scene.idle(15);
        ItemStack book = PonderScenery.book(Shape.Gesture.POINT);
        scene.overlay().showControls(util.vector().topOf(pot), Pointing.DOWN, 60).leftClick().withItem(book);
        scene.overlay().showOutline(PonderPalette.GREEN, pot, util.select().position(pot), 80);
        scene.overlay().showText(95).text("Order finished tea. Each brew needs twelve empty cups and space to serve.")
            .pointAt(util.vector().topOf(pot)).placeNearTarget().attachKeyFrame(); scene.idle(105);
        var resident = PonderScenery.body(scene, PersonBody.RESIDENT.get(), util.vector().topOf(3, 0, 5), 180);
        resident.lookAt(scene, util.vector().centerOf(pot));
        resident.hold(scene, new ItemStack(Items.WATER_BUCKET));
        scene.overlay().showText(95).text("One bucket of recipe liquid: usually water, milk for milk tea. Return the empty bucket.")
            .pointAt(util.vector().topOf(pot)).placeNearTarget().attachKeyFrame(); scene.idle(105);
        resident.hold(scene, new ItemStack(ModItems.BARLEY_TEA_BAG.get()));
        scene.overlay().showText(100).text("Brewing pauses without heat. Reloading uses no extra tea bag or bucket.")
            .pointAt(util.vector().centerOf(pot.below())).placeNearTarget().attachKeyFrame(); scene.idle(110);
        resident.lookAt(scene, util.vector().centerOf(cup));
        resident.hold(scene, new ItemStack(ModItems.TEAPOT.get()));
        scene.world().setBlock(pot, Blocks.AIR.defaultBlockState(), false);
        scene.world().setBlock(cup, ModBlocks.EMPTY_CUP.get().defaultBlockState(), false);
        scene.overlay().showControls(util.vector().topOf(cup), Pointing.DOWN, 65).rightClick().withItem(new ItemStack(ModItems.TEAPOT.get()));
        scene.overlay().showText(100).text("Tea is poured one cup at a time. Your cups stay untouched.")
            .pointAt(util.vector().topOf(cup)).placeNearTarget().attachKeyFrame(); scene.idle(110);
        BlockItem tea = (BlockItem) TeacupRegistry.getItem(TeacupRegistry.BARLEY_TEA);
        scene.world().setBlock(cup, tea.getBlock().defaultBlockState(), false);
        resident.hold(scene, new ItemStack(tea));
        scene.overlay().showText(100).text("Serve all twelve. On failure, restore the pot and return only unused cups.")
            .pointAt(util.vector().topOf(cup)).placeNearTarget().attachKeyFrame(); scene.idle(110);
        scene.world().setBlock(cup, Blocks.AIR.defaultBlockState(), false);
        scene.world().setBlock(pot, ModBlocks.TEAPOT.get().defaultBlockState(), false);
        resident.hold(scene, new ItemStack(tea, 12)); resident.walkTo(scene, util.vector().topOf(1, 0, 2));
        scene.overlay().showText(95).text("The empty pot returns to its station; twelve teas and the bucket enter storage once.")
            .pointAt(util.vector().topOf(store)).placeNearTarget().attachKeyFrame(); scene.idle(105);
        resident.walkTo(scene, util.vector().topOf(3, 0, 5));
        resident.lookAt(scene, util.vector().centerOf(pot));
        resident.hold(scene, TeacupRegistry.getItem(TeacupRegistry.MYSTERY_TEA).getDefaultInstance().copyWithCount(4));
        scene.overlay().showOutline(PonderPalette.RED, pot, util.select().position(pot), 145);
        scene.overlay().showText(145).text("Only Mystery Tea uses unmatched ingredients. It brews longer and requires four cups instead of twelve.")
            .pointAt(util.vector().topOf(pot)).placeNearTarget().attachKeyFrame(); scene.idle(155); scene.markAsFinished();
    }
}
