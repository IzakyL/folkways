package io.github.izakyl.folkways.core.front.client.ponder.scenes;

import io.github.izakyl.folkways.core.front.api.ponder.PonderScenery;
import io.github.izakyl.folkways.core.front.client.ponder.scenes.SearchPanel.Facility;
import io.github.izakyl.folkways.core.front.client.ponder.scenes.SearchPanel.Resident;
import java.util.List;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Searching the book, on a small town whose facilities light up as the search finds them. */
@OnlyIn(Dist.CLIENT)
public final class BookSearchScene {
    private static final int PLATE = 7;

    private static final Facility FARM = new Facility(Items.WHEAT, "farm", "kind.farm", false, false);
    private static final Facility BED = new Facility(Items.RED_BED, "bed", "kind.bed", true, false);
    private static final Facility GUEST = new Facility(Items.BLUE_BED, "guest", "kind.bed", false, false);
    private static final Facility FURNACE = new Facility(Items.FURNACE, "furnace", "kind.station", true, true);
    private static final Facility STORE = new Facility(Items.CHEST, "store", "kind.storage", true, false);

    private record Place(Facility facility, Selection blocks) {
    }

    private BookSearchScene() {
    }

    public static void program(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("book_search", "Searching the book");
        PonderScenery.openWorld(scene, util, PLATE);
        PonderScenery.grassGround(scene, util, PLATE);

        Selection field = util.select().fromTo(0, 1, 4, 1, 1, 5);
        scene.world().setBlocks(util.select().fromTo(0, 0, 4, 1, 0, 5), Blocks.FARMLAND.defaultBlockState(), false);
        scene.world().setBlocks(field, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, CropBlock.MAX_AGE), false);
        Selection bed = bed(scene, util, Blocks.RED_BED, util.grid().at(3, 1, 1));
        Selection guest = bed(scene, util, Blocks.BLUE_BED, util.grid().at(5, 1, 4));
        // To the right, clear of the page drawn over the left of the scene.
        BlockPos furnace = util.grid().at(0, 1, 2);
        scene.world().setBlock(furnace,
            Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, Direction.SOUTH), false);
        BlockPos chest = util.grid().at(1, 1, 1);
        scene.world().setBlock(chest,
            Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH), false);
        scene.world().showSection(util.select().fromTo(0, 0, 0, PLATE - 1, 1, PLATE - 1), Direction.DOWN);
        scene.idle(15);

        List<Place> town = List.of(new Place(FARM, field), new Place(BED, bed), new Place(GUEST, guest),
            new Place(FURNACE, util.select().position(furnace)), new Place(STORE, util.select().position(chest)));
        SearchPanel facilities = SearchPanel.facilities(town.stream().map(Place::facility).toList());
        // What each search finds is pointed at, leaving everything else it lights up clear of the words.
        Vec3 atField = util.vector().topOf(0, 1, 4);
        Vec3 atBed = util.vector().topOf(3, 0, 1);
        Vec3 atGuest = util.vector().topOf(5, 0, 5);
        Vec3 atFurnace = util.vector().topOf(furnace);
        facilities.open(scene);
        scene.idle(20);

        find(scene, facilities, town, SearchPanel.word("query.word").getString());
        say(scene, atField, "Type any word. Whatever has it in its name, kind, group or status is listed.");
        find(scene, facilities, town, SearchPanel.word("query.type").getString());
        say(scene, atGuest, "type: looks at the kind only. This finds the beds.");
        find(scene, facilities, town, SearchPanel.word("query.group").getString());
        say(scene, atFurnace, "group: finds what is in a group, and in the groups inside it.");
        find(scene, facilities, town, "no:group");
        say(scene, atGuest, "no:group finds what is in no group yet. Type it as it stands.");
        find(scene, facilities, town, "is:problem");
        say(scene, atFurnace, "is:problem finds what has a problem. It works on the Facilities page only.");
        find(scene, facilities, town, SearchPanel.word("query.both").getString());
        say(scene, atBed, "Put a space between two terms and both must hold: a bed, and in this group.");
        find(scene, facilities, town, SearchPanel.word("query.except").getString());
        say(scene, atGuest, "A minus sign before a term leaves out what it finds: the beds outside this group.");
        find(scene, facilities, town, SearchPanel.word("query.either").getString());
        say(scene, atGuest, "Write OR between two terms, in capitals, and either will do.");

        SearchPanel residents = SearchPanel.residents(List.of(
            new Resident(Items.WHEAT_SEEDS, "ann", "doing.harvest", true, 1),
            new Resident(Items.CHEST_MINECART, "ben", "doing.haul", true, 3),
            new Resident(Items.LEATHER_BOOTS, "cole", "doing.stroll", false, 0)));
        residents.open(scene);
        scene.idle(20);
        scene.idle(residents.type(scene, SearchPanel.word("query.doing").getString()) + 5);
        say(scene, "The Workforce page has no type: or is:problem. It has doing:, for what residents are doing now.");
        scene.idle(residents.type(scene, "farming:1") + 5);
        say(scene, "Trades work there too: farming:1 finds priority 1 for farming, and farming:off those not allowed to farm.");
        say(scene, "Hover a search box and hold the ponder key to see this lesson again.");
    }

    private static Selection bed(SceneBuilder scene, SceneBuildingUtil util, Block bed, BlockPos head) {
        var state = bed.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        scene.world().setBlock(head, state.setValue(BedBlock.PART, BedPart.HEAD), false);
        scene.world().setBlock(head.south(), state.setValue(BedBlock.PART, BedPart.FOOT), false);
        return util.select().fromTo(head, head.south());
    }

    // Types a search, then lights up in the town what it finds.
    private static void find(SceneBuilder scene, SearchPanel page, List<Place> town, String query) {
        scene.idle(page.type(scene, query) + 5);
        for (Place place : town) {
            if (SearchPanel.finds(place.facility(), query)) {
                scene.overlay().showOutline(PonderPalette.GREEN, place.facility().name(), place.blocks(), 95);
            }
        }
    }

    private static void say(SceneBuilder scene, Vec3 found, String words) {
        scene.overlay().showText(90).text(words).pointAt(found).placeNearTarget().attachKeyFrame();
        scene.idle(100);
    }

    // Of the page alone: nothing in the town is meant.
    private static void say(SceneBuilder scene, String words) {
        scene.overlay().showText(90).text(words).independent(0).attachKeyFrame();
        scene.idle(100);
    }
}
