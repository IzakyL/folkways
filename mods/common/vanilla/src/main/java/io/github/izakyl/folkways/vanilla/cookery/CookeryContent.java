package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.WorkDecorators;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.vanilla.compost.SeedReserves;
import io.github.izakyl.folkways.vanilla.cookery.dining.CookeryDiningTables;
import io.github.izakyl.folkways.vanilla.cookery.farming.CookeryCrops;
import io.github.izakyl.folkways.vanilla.cookery.farming.CookerySickle;
import io.github.izakyl.folkways.vanilla.cookery.gear.CookeryGear;
import io.github.izakyl.folkways.vanilla.cookery.millstone.MillstoneDrive;
import io.github.izakyl.folkways.vanilla.cookery.tavern.TavernSupport;
import io.github.izakyl.folkways.vanilla.cookery.tools.TaskTools;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import java.util.List;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class CookeryContent {
    public static final ResourceLocation ID = id("cookery");
    public static final ResourceLocation STATION = id("kitchen");
    public static final ResourceLocation STOVE = id("stove");
    public static final ResourceLocation PREPARING = id("preparing_food");
    public static final ResourceLocation CHOPPING = id("chopping_food");
    public static final ResourceLocation BREWING = id("brewing");
    public static final ResourceLocation COOKING = id("cooking_food");
    public static final ResourceLocation TAKING = id("serving_food");

    private CookeryContent() {
    }

    public static List<ResourceLocation> stations() { return List.of(STATION, STOVE); }

    public static boolean station(BlockState state) {
        return KitchenStations.find(state).isPresent();
    }

    static void coverageChanged(DefinedFacilities.CoverageChanged change) {
        Colonies.all(change.server()).forEach(colony -> colony.service(ID, CookeryPresence.class)
            .ifPresent(CookeryPresence::coverageChanged));
    }

    static void relate(Relating event) {
        event.defaultParticipation(PersonBody.ID, Stake.urge(ID), Participation.ALWAYS);
    }

    public static void declare(Declaring event) {
        SeedReserves.register(List.of(
            ModItems.WILD_RICE_SEED.get(),
            ModItems.RICE_SEED.get()));
        CookeryDiningTables.register();
        BuiltinKitchenStations.register();
        KitchenFootings.install();
        CookeryDining.register();
        if (OptionalIntegrations.TAVERN.enabled()) {
            TavernSupport.register();
        }
        KitchenPrefab.register();
        KitchenMechanics.declare();
        CookeryCrops.register();
        CookerySickle.register();
        CookeryGear.register(
            colony -> Fronts.of(colony).settings(ID).flag("wear_farmer_armor"),
            (colony, item) -> Fronts.of(colony).settings(ID).items("clothing")
                .filter(items -> Goods.matches(item.getDefaultInstance(), items)).isPresent());
        event.urges(ID, MillstoneDrive::urges);
        TaskTools.register();
        WorkDecorators.register(ID, (colony, work) ->
            colony.service(ID, CookeryPresence.class).map(state -> state.tools().decorate(work)).orElse(work));
        event.colony(ID, scope -> {
            // Shared tools and clothing also serve farms away from the kitchen.
            scope.activeWhileHeld(STATION, STOVE,
                FarmingContent.PLOT,
                WaresContent.STATION);
            scope.activeWhileLicensed(FarmingContent.VOCATION);
            scope.activeWhileKept(TaskTools.ID,
                tag -> !tag.getList("loans", Tag.TAG_COMPOUND).isEmpty());
            CookeryPresence state = new CookeryPresence(scope.colony(), scope.server());
            scope.share(state);
            scope.watch(STATION, state);
            scope.watch(STOVE, state);
            scope.tick(state::tick);
            scope.closed(state::closed);
        });
    }

    public static void enroll(Registering event) {
        for (ResourceLocation delegation : stations()) {
            event.holding(delegation, colony -> colony.service(ID, CookeryPresence.class)
                .map(HoldingKind.class::cast));
        }
        event.enrollment(ID, new Enrollment(List.of(
            new Delegation(STATION, new Shape.Block(state -> !state.is(Blocks.COMPOSTER)
                && !state.is(ModBlocks.STOVE.get())
                && station(state), KitchenStations::anchor),
                PlatformIds.of("kaleidoscope_cookery", "chopping_board")).in(Category.FOOD),
            new Delegation(STOVE, new Shape.Point(state -> state.is(ModBlocks.STOVE.get())),
                PlatformIds.of("kaleidoscope_cookery", "stove")).in(Category.FOOD)),
            new Schema(List.of(
                new Schema.Setting.Flag("wear_farmer_armor", "folkways.settings.cookery.wear_farmer_armor",
                    PlatformIds.of("kaleidoscope_cookery", "farmer_chest_plate"), false),
                new Schema.Setting.Items("clothing", "folkways.settings.cookery.clothing",
                    PlatformIds.of("kaleidoscope_cookery", "straw_hat"),
                    List.of(ItemFilter.tag(TagMod.STRAW_HAT.location()),
                        ItemFilter.tag(PlatformIds.of("kaleidoscope_cookery", "farmer_armor"))))))));
    }

    private static ResourceLocation id(String path) {
        return PlatformIds.of("folkways_vanilla", path);
    }
}
