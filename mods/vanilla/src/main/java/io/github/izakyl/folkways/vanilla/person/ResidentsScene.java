package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.front.api.ponder.PonderScenery.Body;
import io.github.izakyl.folkways.core.front.api.ponder.PonderScenery;
import io.github.izakyl.folkways.core.front.api.ponder.Scenes;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@OnlyIn(Dist.CLIENT)
public final class ResidentsScene {

    private static final int PLATE = 9;
    private static final float FACING_NORTH = 180.0F;
    private static final float FACING_SOUTH = 0.0F;
    private static final float FACING_WEST = 90.0F;

    private ResidentsScene() {
    }

    public static void declare(FMLClientSetupEvent event) {
        event.enqueueWork(() -> Scenes.folder(Scenes.Category.PEOPLE, PersonContent.ID, "folkways.page.person",
            ResourceLocation.withDefaultNamespace("bell"),
            Scenes.scene("folkways_vanilla", "residents", ResidentsScene::program)));
    }

    public static void program(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("residents", "Residents and trades");
        PonderScenery.openWorld(scene, util, PLATE);
        PonderScenery.grassGround(scene, util, PLATE);

        BlockPos chest = util.grid().at(3, 1, 1);
        BlockPos bedHead = util.grid().at(1, 1, 1);
        BlockPos bedFoot = util.grid().at(1, 1, 2);
        BlockPos harvested = util.grid().at(6, 1, 5);

        scene.world().setBlock(chest,
            Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH), false);
        scene.world().setBlock(bedHead, bed(BedPart.HEAD), false);
        scene.world().setBlock(bedFoot, bed(BedPart.FOOT), false);

        Selection bedArea = util.select().fromTo(bedHead, bedFoot);
        Selection field = util.select().fromTo(6, 1, 5, 7, 1, 6);
        scene.world().setBlocks(util.select().fromTo(6, 0, 5, 7, 0, 6),
            Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7), false);
        scene.world().setBlocks(field, ripeWheat(), false);

        Selection pen = util.select().fromTo(1, 1, 6, 3, 1, 8);
        PonderScenery.fence(scene, Blocks.OAK_FENCE, PonderScenery.ring(util, 1, 6, 3, 8, 1));

        scene.world().showSection(util.select().fromTo(0, 0, 0, PLATE - 1, 1, PLATE - 1), Direction.DOWN);
        scene.idle(20);

        Vec3 pasture = util.vector().topOf(2, 0, 7);
        scene.world().createEntity(level -> {
            Cow cow = EntityType.COW.create(level);
            if (cow == null) {
                return null;
            }
            PonderScenery.stand(cow, pasture, FACING_NORTH);
            return cow;
        });
        scene.idle(10);

        scene.overlay().showOutline(PonderPalette.BLUE, "bed", bedArea, 90);
        scene.overlay().showOutline(PonderPalette.OUTPUT, "chest", util.select().position(chest), 90);
        scene.overlay()
            .showText(80)
            .text("In Survival, newcomers need a registered free bed and food stocked for everyone plus one.")
            .pointAt(util.vector().topOf(bedFoot))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(90);

        Vec3 spawnA = util.vector().topOf(4, 0, 2);
        Body residentA = PonderScenery.body(scene, PersonBody.RESIDENT.get(), spawnA, FACING_SOUTH);
        scene.idle(15);

        scene.overlay()
            .showText(100)
            .text("Waiting newcomers arrive more slowly in larger colonies. Choose Workforce → Admit one.")
            .pointAt(spawnA.add(0.0, 1.5, 0.0))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(110);

        Vec3 spawnB = util.vector().topOf(3, 0, 3);
        Body residentB = PonderScenery.body(scene, PersonBody.RESIDENT.get(), spawnB, FACING_SOUTH);
        scene.idle(10);

        scene.overlay().showOutline(PonderPalette.GREEN, "field", field, 150);
        scene.overlay().showOutline(PonderPalette.OUTPUT, "pen", pen, 150);
        scene.overlay()
            .showText(110)
            .text("In Workforce, click a resident's trade cell to toggle it; scroll to rank trades, not tasks, from 1–4.")
            .pointAt(util.vector().topOf(4, 0, 4).add(0.0, 1.5, 0.0))
            .attachKeyFrame();
        scene.idle(20);

        residentA.walkTo(scene, util.vector().topOf(6, 0, 4));
        residentB.walkTo(scene, util.vector().topOf(2, 0, 5));
        scene.idle(60);

        scene.world().destroyBlock(harvested);
        scene.idle(15);
        scene.world().setBlock(harvested, youngWheat(), false);
        scene.idle(10);

        scene.overlay()
            .showText(100)
            .text("Work earns XP. Each level rolls a trade perk; 3, 6 and 10 also roll shared perks. Check the resident window.")
            .pointAt(util.vector().topOf(harvested))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(110);

        scene.overlay()
            .showText(100)
            .text("Newcomers draw from Workforce's Name pool and Look pool; edit either in the resident window.")
            .pointAt(residentB.at().add(0.0, 1.8, 0.0))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(110);

        Vec3 lurking = util.vector().topOf(8, 0, 4);
        scene.world().createEntity(level -> {
            Zombie zombie = EntityType.ZOMBIE.create(level);
            if (zombie == null) {
                return null;
            }
            PonderScenery.stand(zombie, lurking, FACING_WEST);
            return zombie;
        });
        scene.idle(20);
        residentA.hold(scene, ItemStack.EMPTY);
        residentA.walkTo(scene, util.vector().topOf(3, 0, 4));
        scene.overlay()
            .showText(90)
            .text("Residents flee work when hit by mobs or players, or set ablaze.")
            .pointAt(residentA.at().add(0.0, 1.5, 0.0))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(100);

        residentA.turnTo(scene, FACING_SOUTH);
        scene.overlay()
            .showText(90)
            .text("All colony members are notified when a resident dies.")
            .pointAt(residentA.at().add(0.0, 1.5, 0.0))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(100);
    }

    private static BlockState bed(BedPart part) {
        return Blocks.RED_BED.defaultBlockState()
            .setValue(BedBlock.FACING, Direction.NORTH)
            .setValue(BedBlock.PART, part);
    }

    private static BlockState ripeWheat() {
        return Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7);
    }

    private static BlockState youngWheat() {
        return Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 0);
    }
}
