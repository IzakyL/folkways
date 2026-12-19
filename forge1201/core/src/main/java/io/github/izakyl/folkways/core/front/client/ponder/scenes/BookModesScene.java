package io.github.izakyl.folkways.core.front.client.ponder.scenes;

import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.api.ponder.PonderScenery;
import java.util.List;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class BookModesScene {

    private static final int PLATE = 7;
    private static final String DRAFT = "draft";

    private BookModesScene() {
    }

    public static void program(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("book_modes", "One book, three gestures");
        PonderScenery.openWorld(scene, util, PLATE);
        PonderScenery.grassGround(scene, util, PLATE);

        BlockPos chest = util.grid().at(1, 1, 1);
        scene.world().setBlock(chest,
            Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH), false);
        scene.world().showSection(util.select().fromTo(0, 0, 0, PLATE - 1, 1, PLATE - 1), Direction.DOWN);
        scene.idle(20);

        ItemStack pointBook = SceneBooks.book(Shape.Gesture.POINT);
        ItemStack boxBook = SceneBooks.book(Shape.Gesture.BOX);
        ItemStack lineBook = SceneBooks.book(Shape.Gesture.LINE);

        Selection chestArea = util.select().position(chest);
        Selection framed = util.select().fromTo(3, 1, 1, 5, 2, 3);
        Selection pushed = util.select().fromTo(3, 1, 1, 6, 2, 3);
        Vec3 middle = util.vector().topOf(3, 0, 3);
        List<Vec3> stops = List.of(
            util.vector().topOf(0, 0, 5),
            util.vector().topOf(2, 0, 6),
            util.vector().topOf(4, 0, 5),
            util.vector().topOf(6, 0, 6));

        scene.overlay()
            .showText(70)
            .text("Left-click with the book to act on the world. What it does depends on its gesture, which shows on the book itself.")
            .pointAt(middle)
            .attachKeyFrame();
        scene.idle(80);

        scene.overlay().showControls(util.vector().topOf(chest), Pointing.DOWN, 110)
            .leftClick()
            .withItem(pointBook);
        scene.idle(30);
        scene.overlay().showOutline(PonderPalette.GREEN, "member", chestArea, 80);
        scene.overlay()
            .showText(80)
            .text("Taking in: left-click a block or creature to add it to the colony. Click again to remove it.")
            .pointAt(util.vector().blockSurface(chest, Direction.SOUTH))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(90);

        scene.overlay().showControls(middle, Pointing.DOWN, 110)
            .scroll()
            .whileSneaking()
            .withItem(pointBook);
        scene.idle(30);
        scene.overlay()
            .showText(80)
            .text("Sneak and scroll to turn the book to its next gesture: taking in, marking out a box, or drawing a line.")
            .pointAt(middle)
            .attachKeyFrame();
        scene.idle(90);

        scene.overlay().showControls(util.vector().topOf(3, 0, 1), Pointing.DOWN, 30)
            .leftClick()
            .withItem(boxBook);
        scene.idle(35);
        scene.overlay().showControls(util.vector().topOf(5, 0, 3), Pointing.DOWN, 40)
            .leftClick()
            .withItem(boxBook);
        scene.idle(35);
        scene.overlay().showOutline(PonderPalette.WHITE, DRAFT, framed, 100);
        scene.overlay()
            .showText(80)
            .text("Marking out: left-click two opposite corners to mark out a box.")
            .pointAt(util.vector().topOf(4, 0, 2))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(90);

        Vec3 eastFace = util.vector().blockSurface(util.grid().at(5, 1, 2), Direction.EAST);
        scene.overlay().showControls(eastFace, Pointing.LEFT, 60)
            .scroll()
            .whileCTRL()
            .withItem(boxBook);
        scene.idle(25);
        scene.overlay().showOutline(PonderPalette.WHITE, DRAFT, pushed, 110);
        scene.overlay()
            .showText(100)
            .text("Hold Ctrl (Cmd on Mac) and scroll. Before the box is done, this sets how far out a Ctrl-click places a corner. After, it pushes or pulls the face you aim at.")
            .pointAt(eastFace)
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(110);

        scene.overlay().showOutline(PonderPalette.WHITE, DRAFT, pushed, 100);
        scene.overlay().showControls(util.vector().topOf(4, 1, 2), Pointing.DOWN, 40)
            .rightClick()
            .withItem(boxBook);
        scene.idle(45);
        scene.overlay()
            .showText(90)
            .text("Right-click to finish. The book asks what the box becomes, such as a farm or a pasture, and its card opens.")
            .pointAt(util.vector().topOf(4, 1, 2))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(100);

        int lineHold = 170;
        for (int at = 0; at < stops.size(); at++) {
            Vec3 stop = stops.get(at);
            scene.overlay().showControls(stop, Pointing.DOWN, 20).leftClick().withItem(lineBook);
            scene.idle(12);
            if (at > 0) {
                scene.overlay().showLine(PonderPalette.WHITE, stops.get(at - 1), stop, lineHold);
            }
            scene.idle(8);
            lineHold -= 20;
        }
        scene.overlay()
            .showText(80)
            .text("Drawing a line: each left-click adds a point. Right-click to finish and choose what the route becomes.")
            .pointAt(stops.get(2))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(80);

        scene.overlay().showControls(stops.get(3), Pointing.DOWN, 40)
            .leftClick()
            .whileSneaking()
            .withItem(lineBook);
        scene.idle(30);
        scene.overlay()
            .showText(70)
            .text("Sneak and left-click to throw away the box or line you are drawing.")
            .pointAt(stops.get(3))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(80);

        scene.overlay().showOutline(PonderPalette.BLUE, "zone", framed, 110);
        scene.overlay().showControls(util.vector().topOf(4, 1, 2), Pointing.DOWN, 40)
            .rightClick()
            .withItem(pointBook);
        scene.idle(45);
        scene.overlay()
            .showText(90)
            .text("Right-click an area, route or block the colony already holds to open its card. Anywhere else, it opens the book.")
            .pointAt(util.vector().topOf(4, 1, 2))
            .placeNearTarget()
            .attachKeyFrame();
        scene.idle(100);
    }
}
