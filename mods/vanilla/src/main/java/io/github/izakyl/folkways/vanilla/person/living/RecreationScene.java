package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.front.api.ponder.PonderScenery;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class RecreationScene {
    private RecreationScene() { }

    public static void program(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("recreation", "Recreation and pets");
        PonderScenery.openWorld(scene, util, 7);
        PonderScenery.grassGround(scene, util, 7);
        scene.world().setBlock(util.grid().at(1, 1, 1), Blocks.POPPY.defaultBlockState(), false);
        scene.world().setBlock(util.grid().at(5, 1, 2), Blocks.DANDELION.defaultBlockState(), false);
        scene.world().setBlock(util.grid().at(1, 1, 4), Blocks.OXEYE_DAISY.defaultBlockState(), false);
        scene.world().showSection(util.select().fromTo(0, 0, 0, 6, 1, 6), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showOutline(PonderPalette.GREEN, "garden", util.select().fromTo(1, 0, 1, 5, 1, 5), 105);
        var first = PonderScenery.body(scene, PersonBody.RESIDENT.get(), util.vector().topOf(3, 0, 5), 180);
        first.walkTo(scene, util.vector().topOf(3, 0, 3));
        scene.overlay().showText(105)
            .text("Relaxing among flowers restores more recreation than strolling.")
            .pointAt(util.vector().topOf(2, 0, 2)).placeNearTarget().attachKeyFrame();
        scene.idle(115);
        var second = PonderScenery.body(scene, PersonBody.RESIDENT.get(), util.vector().topOf(5, 0, 4), 90);
        second.walkTo(scene, util.vector().topOf(4, 0, 3));
        first.lookAt(scene, second.at());
        second.lookAt(scene, first.at());
        scene.world().modifyEntities(ResidentEntity.class, resident ->
            resident.leisureMotion("relaxing"));
        scene.overlay().showText(110)
            .text("Residents chat with neighbors throughout the day. Playing with pets also restores recreation. When it runs low, they may take a break.")
            .pointAt(first.at().add(0, 1.5, 0)).placeNearTarget().attachKeyFrame();
        scene.idle(120);
        scene.overlay().showText(120)
            .text("With 3+ residents in Modest rooms or better, pets may spawn every half day if mob spawning is enabled and a safe spot exists.")
            .pointAt(util.vector().topOf(2, 0, 4)).placeNearTarget().attachKeyFrame();
        scene.idle(130);
        PonderScenery.body(scene, EntityType.CAT, util.vector().topOf(2, 0, 4), 270);
        scene.world().modifyEntities(ResidentEntity.class, resident -> resident.leisureMotion(""));
        first.walkTo(scene, util.vector().topOf(3, 0, 4));
        first.lookAt(scene, util.vector().topOf(2, 0, 4));
        scene.world().modifyEntities(ResidentEntity.class, resident -> {
            if (resident.getX() < 4) { resident.leisureMotion("petting"); }
        });
        scene.overlay().showText(120)
            .text("One untamed pet per three well-housed residents: cats at 3+, wolves at 6+, parrots at 10+. Residents also play with members' tamed pets.")
            .pointAt(util.vector().topOf(2, 0, 4)).placeNearTarget().attachKeyFrame();
        scene.idle(130);
    }
}
