package io.github.izakyl.folkways.vanilla.cookery.tools;

import static io.github.izakyl.folkways.vanilla.cookery.CookeryRecipes.value;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.KitchenwareRacksBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.api.ponder.PonderScenery;
import io.github.izakyl.folkways.core.shell.cookery.api.KitchenBindings;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

public final class SharedToolsScene {
    private SharedToolsScene() { }

    public static void program(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("cookery_tools", "Shared kitchen tools");
        PonderScenery.openWorld(scene, util, 9);
        PonderScenery.grassGround(scene, util, 9);
        BlockPos rack = util.grid().at(2, 1, 2);
        BlockPos store = util.grid().at(1, 1, 6);
        BlockPos table = util.grid().at(4, 1, 2);
        BlockPos firstBoard = util.grid().at(6, 1, 2);
        BlockPos secondBoard = util.grid().at(6, 1, 6);
        scene.world().setBlock(rack, value(ModBlocks.KITCHENWARE_RACKS).defaultBlockState(), false);
        scene.world().setBlock(store, Blocks.CHEST.defaultBlockState(), false);
        scene.world().setBlock(table, Blocks.CRAFTING_TABLE.defaultBlockState(), false);
        scene.world().setBlock(firstBoard, value(ModBlocks.CHOPPING_BOARD).defaultBlockState(), false);
        scene.world().setBlock(secondBoard, value(ModBlocks.CHOPPING_BOARD).defaultBlockState(), false);
        scene.world().modifyBlockEntity(rack, KitchenwareRacksBlockEntity.class,
            holder -> KitchenBindings.write(holder, 0, new ItemStack(value(ModItems.IRON_KITCHEN_KNIFE))));
        scene.world().showSection(util.select().fromTo(0, 0, 0, 8, 2, 8), Direction.DOWN);
        scene.idle(15);
        ItemStack book = PonderScenery.book(Shape.Gesture.POINT);

        scene.overlay().showControls(util.vector().topOf(rack), Pointing.DOWN, 65).leftClick().withItem(book);
        scene.overlay().showText(95).text("Take in the rack as a store. Its two slots hold one tool each. Extra tools go to other stores.")
            .pointAt(util.vector().topOf(rack)).placeNearTarget().attachKeyFrame();
        scene.idle(105);

        var first = PonderScenery.body(scene, PersonBody.RESIDENT.get(), util.vector().topOf(4, 0, 4), 180);
        var second = PonderScenery.body(scene, PersonBody.RESIDENT.get(), util.vector().topOf(5, 0, 6), 180);
        scene.overlay().showText(95).text("Tasks borrow knives, kitchen shovels or sickles until done, not per crafter.")
            .pointAt(first.at().add(0, 1, 0)).placeNearTarget().attachKeyFrame();
        scene.idle(105);
        first.walkTo(scene, util.vector().topOf(2, 0, 3));
        first.lookAt(scene, util.vector().centerOf(rack));
        scene.world().modifyBlockEntity(rack, KitchenwareRacksBlockEntity.class,
            holder -> KitchenBindings.write(holder, 0, ItemStack.EMPTY));
        first.hold(scene, new ItemStack(value(ModItems.IRON_KITCHEN_KNIFE)));
        first.walkTo(scene, util.vector().topOf(6, 0, 3));
        first.lookAt(scene, util.vector().centerOf(firstBoard));
        scene.overlay().showOutline(PonderPalette.GREEN, firstBoard, util.select().position(firstBoard), 90);
        scene.overlay().showText(95).text("One knife, one task. Waiting tasks don't trigger another knife order.")
            .pointAt(util.vector().topOf(secondBoard)).placeNearTarget().attachKeyFrame();
        scene.idle(105);
        first.walkTo(scene, util.vector().topOf(2, 0, 3));
        first.lookAt(scene, util.vector().centerOf(rack));
        first.hold(scene, ItemStack.EMPTY);
        scene.world().modifyBlockEntity(rack, KitchenwareRacksBlockEntity.class,
            holder -> KitchenBindings.write(holder, 0, new ItemStack(value(ModItems.IRON_KITCHEN_KNIFE))));
        first.walkTo(scene, util.vector().topOf(3, 0, 3));
        second.walkTo(scene, util.vector().topOf(2, 0, 3));
        second.lookAt(scene, util.vector().centerOf(rack));
        scene.world().modifyBlockEntity(rack, KitchenwareRacksBlockEntity.class,
            holder -> KitchenBindings.write(holder, 0, ItemStack.EMPTY));
        second.hold(scene, new ItemStack(value(ModItems.IRON_KITCHEN_KNIFE)));
        second.walkTo(scene, util.vector().topOf(6, 0, 5));
        second.lookAt(scene, util.vector().centerOf(secondBoard));
        scene.overlay().showText(90).text("Tools return to allowed racks first, then storage, retaining names, enchantments and wear.")
            .pointAt(util.vector().topOf(rack)).placeNearTarget().attachKeyFrame();
        scene.idle(100);
        second.walkTo(scene, util.vector().topOf(2, 0, 3));
        second.lookAt(scene, util.vector().centerOf(rack));
        second.hold(scene, ItemStack.EMPTY);
        scene.world().modifyBlockEntity(rack, KitchenwareRacksBlockEntity.class,
            holder -> KitchenBindings.write(holder, 0, new ItemStack(value(ModItems.IRON_KITCHEN_KNIFE))));
        second.walkTo(scene, util.vector().topOf(3, 0, 5));

        // A later use wears out the returned knife before the missing-tool example starts.
        first.walkTo(scene, util.vector().topOf(2, 0, 3));
        first.lookAt(scene, util.vector().centerOf(rack));
        scene.world().modifyBlockEntity(rack, KitchenwareRacksBlockEntity.class,
            holder -> KitchenBindings.write(holder, 0, ItemStack.EMPTY));
        ItemStack wornKnife = new ItemStack(value(ModItems.IRON_KITCHEN_KNIFE));
        wornKnife.setDamageValue(wornKnife.getMaxDamage() - 1);
        first.hold(scene, wornKnife);
        first.walkTo(scene, util.vector().topOf(6, 0, 3));
        first.lookAt(scene, util.vector().centerOf(firstBoard));
        scene.overlay().showOutline(PonderPalette.RED, firstBoard, util.select().position(firstBoard), 35);
        scene.idle(25);
        scene.world().modifyEntities(LivingEntity.class, resident -> {
            if (resident.getMainHandItem().is(value(ModItems.IRON_KITCHEN_KNIFE))) {
                resident.handleEntityEvent((byte) 47);
                resident.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
        });
        scene.idle(10);
        scene.overlay().showOutline(PonderPalette.BLUE, table, util.select().position(table), 100);
        first.walkTo(scene, util.vector().topOf(4, 0, 3));
        first.lookAt(scene, util.vector().centerOf(table));
        first.hold(scene, new ItemStack(Items.IRON_INGOT));
        scene.overlay().showText(105).text("Make tools before food, but only if none are usable or incoming.")
            .pointAt(util.vector().topOf(table)).placeNearTarget().attachKeyFrame();
        scene.idle(115);
        first.hold(scene, new ItemStack(value(ModItems.IRON_KITCHEN_KNIFE)));
        first.walkTo(scene, util.vector().topOf(2, 0, 3));
        first.lookAt(scene, util.vector().centerOf(rack));
        first.hold(scene, ItemStack.EMPTY);
        scene.world().modifyBlockEntity(rack, KitchenwareRacksBlockEntity.class,
            holder -> KitchenBindings.write(holder, 0, new ItemStack(value(ModItems.IRON_KITCHEN_KNIFE))));
        scene.overlay().showText(95).text("For two parallel tasks, Maintain knives with Min and Target at 2. Borrowed knives count.")
            .pointAt(util.vector().topOf(store)).placeNearTarget().attachKeyFrame();
        scene.idle(105);
        scene.world().modifyBlockEntity(rack, KitchenwareRacksBlockEntity.class,
            holder -> KitchenBindings.write(holder, 1, new ItemStack(value(ModItems.IRON_KITCHEN_KNIFE))));
        scene.overlay().showOutline(PonderPalette.GREEN, rack, util.select().position(rack), 90);
        scene.overlay().showText(95).text("Settings → Trade tools controls allowed tools. Empty means none; more residents don't create more tools.")
            .pointAt(util.vector().topOf(rack)).placeNearTarget().attachKeyFrame();
        scene.idle(105);
        scene.markAsFinished();
    }
}
