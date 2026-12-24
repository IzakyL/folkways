package io.github.izakyl.folkways.vanilla.cookery.gear;

import static io.github.izakyl.folkways.vanilla.cookery.CookeryRecipes.value;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.ponder.PonderScenery;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;

public final class EquipmentScene {
    private EquipmentScene() { }

    public static void program(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("cookery_equipment", "Farm clothing and sickles");
        PonderScenery.openWorld(scene, util, 9);
        PonderScenery.grassGround(scene, util, 9);
        scene.world().setBlocks(util.select().fromTo(2, 0, 3, 5, 0, 3), Blocks.FARMLAND.defaultBlockState(), false);
        scene.world().setBlocks(util.select().fromTo(2, 1, 3, 5, 1, 3), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7), false);
        scene.world().setBlock(util.grid().at(1, 2, 1), value(ModBlocks.KITCHENWARE_RACKS).defaultBlockState(), false);
        scene.world().setBlock(util.grid().at(1, 1, 1), Blocks.CHEST.defaultBlockState(), false);
        scene.world().showSection(util.select().fromTo(0, 0, 0, 8, 3, 8), Direction.DOWN);
        var farmer = PonderScenery.body(scene, PersonBody.RESIDENT.get(), util.vector().topOf(3, 0, 5), 180);
        farmer.hold(scene, new ItemStack(value(ModItems.STRAW_HAT)));
        scene.overlay().showText(90).text("The straw hat is part of the farmer outfit for flooded fields. Residents borrow no clothing for ordinary farm or kitchen work.")
            .pointAt(util.vector().topOf(3, 2, 5)).placeNearTarget().attachKeyFrame();
        scene.idle(40);
        farmer.hold(scene, ItemStack.EMPTY);
        scene.idle(60);

        scene.overlay().showText(90).text("You can choose which farm clothes residents may borrow. They keep any clothes they already wear.")
            .pointAt(util.vector().topOf(3, 2, 5)).placeNearTarget().attachKeyFrame();
        scene.idle(100);

        var sickle = BuiltInRegistries.ITEM.getOptional(PlatformIds.of("kaleidoscope_cookery", "sickle"));
        if (sickle.isPresent()) {
            var plot = util.select().fromTo(2, 0, 3, 5, 1, 3);
            scene.overlay().showOutline(PonderPalette.GREEN, plot, plot, 100);
            scene.overlay().showText(100).text("Hand-picked tea regrows at age 3, tomatoes and chilies at 5. Harvest method: Sickle cuts whole plants.")
                .pointAt(util.vector().topOf(3, 1, 3)).placeNearTarget().attachKeyFrame();
            scene.idle(110);
            farmer.walkTo(scene, util.vector().topOf(3, 0, 4));
            farmer.hold(scene, new ItemStack(sickle.get()));
            scene.world().setBlock(util.grid().at(3, 1, 3), Blocks.WHEAT.defaultBlockState(), false);
            scene.overlay().showText(100).text("Borrowed sickles cut only the assigned crop.")
                .pointAt(util.vector().topOf(3, 1, 3)).placeNearTarget().attachKeyFrame();
            scene.idle(110);

            farmer.walkTo(scene, util.vector().topOf(2, 0, 1));
            farmer.lookAt(scene, util.vector().centerOf(1, 2, 1));
            scene.overlay().showText(100).text("Shared knives, kitchen shovels and sickles are made if missing, waited for if busy, then returned to racks or storage.")
                .pointAt(util.vector().topOf(1, 2, 1)).placeNearTarget().attachKeyFrame();
            scene.idle(50);
            farmer.hold(scene, ItemStack.EMPTY);
            scene.idle(60);
        }

        scene.world().setBlocks(util.select().fromTo(5, 1, 5, 7, 2, 7), Blocks.WATER.defaultBlockState(), false);
        farmer.walkTo(scene, util.vector().topOf(6, 0, 6));
        scene.world().modifyEntities(ResidentEntity.class, resident -> {
            resident.setItemSlot(EquipmentSlot.HEAD, new ItemStack(value(ModItems.STRAW_HAT)));
            resident.setItemSlot(EquipmentSlot.CHEST, new ItemStack(value(ModItems.FARMER_CHEST_PLATE)));
            resident.setItemSlot(EquipmentSlot.LEGS, new ItemStack(value(ModItems.FARMER_LEGGINGS)));
            resident.setItemSlot(EquipmentSlot.FEET, new ItemStack(value(ModItems.FARMER_BOOTS)));
        });
        scene.overlay().showText(100).text("Residents borrow all four pieces for flooded fields. Cookery's water movement bonus requires the full outfit. The hat alone won't do.")
            .pointAt(util.vector().topOf(6, 1, 6)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
    }
}
