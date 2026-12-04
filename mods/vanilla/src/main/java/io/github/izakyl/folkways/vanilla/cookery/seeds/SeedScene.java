package io.github.izakyl.folkways.vanilla.cookery.seeds;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import io.github.izakyl.folkways.core.front.api.ponder.PonderScenery;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class SeedScene {
    private SeedScene() { }

    public static void program(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("cookery_seeds", "Seeds and composting");
        PonderScenery.openWorld(scene, util, 15);
        PonderScenery.grassGround(scene, util, 15);
        var chest = util.grid().at(2, 1, 2);
        var compost = util.grid().at(12, 1, 12);
        scene.world().setBlock(chest, Blocks.CHEST.defaultBlockState(), false);
        scene.world().setBlock(compost, Blocks.COMPOSTER.defaultBlockState(), false);
        scene.world().setBlocks(util.select().fromTo(5, 1, 5, 9, 1, 9), Blocks.SHORT_GRASS.defaultBlockState(), false);
        scene.world().showSection(util.select().fromTo(0, 0, 0, 14, 3, 14), Direction.DOWN);
        var patch = util.select().fromTo(0, 0, 0, 14, 1, 14);
        scene.overlay().showOutline(PonderPalette.GREEN, patch, patch, 100);
        scene.overlay().showText(100).text("Mark an area, right-click and choose Seed grassland. Straw hats gather short grass only during seed shortages.")
            .pointAt(util.vector().topOf(7, 0, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        var farmer = PonderScenery.body(scene, PersonBody.RESIDENT.get(), util.vector().topOf(7, 0, 10), 180);
        scene.world().modifyEntities(ResidentEntity.class, resident -> resident.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModItems.STRAW_HAT.get())));
        scene.world().destroyBlock(util.grid().at(7, 1, 9));
        farmer.hold(scene, new ItemStack(ModItems.TOMATO_SEED.get()));
        scene.overlay().showText(100).text("Normal drop rates apply. Grow rare seeds yourself; other crops need farms or recipes.")
            .pointAt(util.vector().topOf(7, 1, 9)).placeNearTarget().attachKeyFrame();
        scene.idle(50);
        scene.world().setBlock(util.grid().at(7, 0, 11), Blocks.FARMLAND.defaultBlockState(), false);
        scene.world().setBlock(util.grid().at(7, 1, 11), ModBlocks.TOMATO_CROP.get().defaultBlockState(), false);
        farmer.lookAt(scene, util.vector().centerOf(7, 1, 11));
        farmer.hold(scene, ItemStack.EMPTY);
        scene.idle(60);

        scene.world().modifyBlockEntity(chest, ChestBlockEntity.class, store -> store.setItem(0, new ItemStack(ModItems.TOMATO_SEED.get(), 64)));
        farmer.hold(scene, new ItemStack(ModItems.TOMATO_SEED.get(), 21));
        scene.overlay().showText(110).text("Settings → Composting toggles composting and sets reserves (64 default, adjustable per seed). Sowing, incoming and ordered seeds are protected.")
            .pointAt(util.vector().topOf(chest)).placeNearTarget().attachKeyFrame();
        scene.idle(120);
        farmer.walkTo(scene, util.vector().topOf(11, 0, 12));
        farmer.lookAt(scene, util.vector().centerOf(compost));
        scene.world().setBlock(compost, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 7), false);
        farmer.hold(scene, ItemStack.EMPTY);
        scene.overlay().showText(100).text("No straw hat needed. Compost only full surplus batches: 21 wheat seeds fill an empty composter.")
            .pointAt(util.vector().topOf(compost)).placeNearTarget().attachKeyFrame();
        scene.idle(50);
        scene.idle(60);

        scene.world().setBlock(compost, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 7), false);
        farmer.hold(scene, ItemStack.EMPTY);
        scene.overlay().showText(100).text("Ripe bone meal is collected even when automatic composting is off.")
            .pointAt(util.vector().topOf(compost)).placeNearTarget().attachKeyFrame();
        scene.idle(20);
        scene.world().setBlock(compost, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 8), false);
        scene.idle(25);
        scene.world().setBlock(compost, Blocks.COMPOSTER.defaultBlockState(), false);
        farmer.hold(scene, new ItemStack(Items.BONE_MEAL));
        scene.idle(65);

        scene.world().setBlock(util.grid().at(7, 1, 11), Blocks.AIR.defaultBlockState(), false);
        scene.world().setBlock(util.grid().at(7, 0, 11), Blocks.GRASS_BLOCK.defaultBlockState(), false);
        farmer.walkTo(scene, util.vector().topOf(7, 0, 7));
        scene.world().setBlocks(util.select().fromTo(5, 1, 5, 9, 1, 9), Blocks.AIR.defaultBlockState(), false);
        scene.overlay().showOutline(PonderPalette.GREEN, patch, patch, 120);
        scene.overlay().showText(110).text("Restore short grass with bone meal needs bone meal and a safe, flat 15×15 patch inside the area.")
            .pointAt(util.vector().topOf(7, 0, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(55);
        farmer.hold(scene, ItemStack.EMPTY);
        scene.world().setBlocks(util.select().fromTo(6, 1, 6, 8, 1, 8), Blocks.SHORT_GRASS.defaultBlockState(), false);
        scene.idle(65);
    }
}
