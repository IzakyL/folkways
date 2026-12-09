package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.effect.Flag;
import io.github.izakyl.folkways.core.effect.Modifier;
import io.github.izakyl.folkways.core.effect.Stat;
import io.github.izakyl.folkways.core.effect.perk.Perk;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class FarmingContent {

    public static final ResourceLocation TILLING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "tilling");

    public static final ResourceLocation PLANTING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "planting");

    public static final ResourceLocation HARVESTING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "harvesting");

    public static final ResourceLocation FERTILIZING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "fertilizing");

    public static final ResourceLocation FELLING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "felling");

    public static final ResourceLocation ID =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "farming");

    public static final ResourceLocation VOCATION =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "farming");

    public static final ResourceLocation PLOT =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "farm");

    public static final String QUICK_HANDS = "farming_quick_hands";
    public static final String REPLANT = "farming_replant";

    public static final String CHAIN_HARVEST = "farming_chain_harvest";
    public static final String BOUNTIFUL = "farming_bountiful";
    public static final String CARE = "farming_care";
    public static final Stat CHAIN = stat("chain_harvest", 7);
    public static final Stat HARVEST_BONUS = stat("harvest_bonus", 1);
    public static final Stat SEED_SAVING = stat("seed_saving", 1);
    public static final Stat GROWTH = stat("crop_growth", 1);

    private static Stat stat(String name, double max) {
        return new Stat(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", name), 0, 0, max);
    }

    // Whether a crop cut whole is sown again from its own seed as it is cut.
    public static final Flag REPLANTS = new Flag(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "replants"));

    static final int CELL_TICKS = 10;

    static final int PICK_TICKS = 40;

    static final int PICK_TICKS_PER_FRUIT = 20;

    static final int FELL_TICKS_PER_LOG = 12;

    static final int FELL_TICKS_PER_LEAF = 2;

    public static final String CROP = "crop";
    public static final String HARVEST_MODE = "harvest_mode";

    // Whether residents pull up the grass and flowers standing on ground the plot wants tilled.
    public static final Schema.Setting CLEAR_GRASS = new Schema.Setting.Flag("clear_grass",
        "folkways.settings.farm.clear_grass", ResourceLocation.withDefaultNamespace("short_grass"), true);

    public static final Schema.Setting CLEAR_FLOWERS = new Schema.Setting.Flag("clear_flowers",
        "folkways.settings.farm.clear_flowers", ResourceLocation.withDefaultNamespace("poppy"), true);

    public static final Schema.Setting.Count BONE_MEAL_PER_DAY = new Schema.Setting.Count("bone_meal_per_day",
        "folkways.settings.farm.bone_meal_per_day", ResourceLocation.withDefaultNamespace("bone_meal"), 0, 256, 0);

    // Work done in one go takes longer the more of it there is, but less and less so: one unit of it takes the
    // unit's ticks, and every doubling after that as many again.
    static int ticksFor(int unit, double amount) {
        return Math.max(1, (int) Math.round(unit * Math.log1p(amount) / Math.log(2)));
    }

    private static final VocationSpec SPEC = new VocationSpec(VOCATION,
        List.of(
            new Perk(QUICK_HANDS, 3, Perk.Grant.haste(VOCATION, FolkwaysVanillaConfig::farmingHaste)),
            new Perk(CHAIN_HARVEST, 3, Perk.Grant.added(CHAIN, () -> List.of(1, 2, 4))),
            new Perk(BOUNTIFUL, 3, Perk.Grant.added(HARVEST_BONUS, () -> List.of(.1, .2, .35))),
            new Perk(REPLANT, 3, rank -> List.of(Modifier.grant(REPLANTS),
                Modifier.add(SEED_SAVING, new double[] {0, .15, .3}[rank - 1]))),
            new Perk(CARE, 3, Perk.Grant.added(GROWTH, () -> List.of(.1, .2, .35)))),
        List.of(ItemSpec.of(ItemTags.HOES)));

    private static final Workload.Haste HASTE = Workload.Haste.of(VOCATION);

    public static double haste(Worker who) {
        return HASTE.of(who);
    }

    private static boolean bushes;

    public static void declare(Declaring declaring) {
        synchronized (FarmingContent.class) {
            if (!bushes) {
                CropBehaviors.register(new BerryBush(Blocks.SWEET_BERRY_BUSH, Items.SWEET_BERRIES));
                bushes = true;
            }
        }
        declaring.vocation(SPEC.ordered(100).grouped(VocationGroup.GATHERING));
        declaring.colony(ID, scope -> {
            scope.activeWhileHeld(PLOT);
            FarmPresence state = new FarmPresence(scope.colony(), scope.server());
            scope.share(state);
            scope.tick(state::tick);
            scope.closed(state::closed);
        });
    }

    public static void enroll(Registering registering) {
        registering.holding(PLOT,
            colony -> colony.service(ID, FarmPresence.class).map(HoldingKind.class::cast));
        registering.enrollment(ID, new Enrollment(
            List.of(new Delegation(PLOT, new Shape.Volume(FolkwaysVanillaConfig.maxFarmCells()),
                new Schema(List.of(crop(), harvestMode(), CLEAR_GRASS, CLEAR_FLOWERS, BONE_MEAL_PER_DAY)),
                ResourceLocation.withDefaultNamespace("wheat")).in(Category.FOOD)),
            Schema.none()));
    }

    public static Vocation trade() {
        return Vocations.required(VOCATION);
    }

    // What a farmer pulls up before tilling, for work that weeds ground it never tills: the grass, the flowers, or both.
    public static boolean weed(BlockState state, boolean grass, boolean flowers) {
        return new Tillage.Clearing(grass, flowers).clears(state);
    }

    private static Schema.Setting harvestMode() {
        return new Schema.Setting.Choice(HARVEST_MODE, "folkways.settings.harvest_mode",
            ResourceLocation.withDefaultNamespace("shears"), HarvestMethods.choices(), HarvestMethods.PICK);
    }

    private static Schema.Setting crop() {
        return new Schema.Setting.Choice(CROP, "folkways.settings.crop",
            ResourceLocation.withDefaultNamespace("wheat_seeds"),
            Crop.sowable(), ResourceLocation.withDefaultNamespace("wheat"));
    }
}
