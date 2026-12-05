package io.github.izakyl.folkways.vanilla.pasture;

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
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

public final class PastureContent {

    public static final ResourceLocation SHEARING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "shearing");

    public static final ResourceLocation FEEDING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "feeding");

    public static final ResourceLocation CULLING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "culling");

    public static final ResourceLocation GLEANING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "gleaning");

    public static final ResourceLocation MILKING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "milking");

    public static final ResourceLocation ID =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "pasture");

    public static final ResourceLocation PASTURE = ID;

    // The tag an animal taken out of a pen for other work carries, kept with the animal through saves.
    public static final String CLAIMED = "folkways_claimed";

    public static final ResourceLocation APIARY = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "apiary");
    public static final ResourceLocation HARVESTING_HONEY =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "harvesting_honey");
    public static final Schema.Setting PRODUCT = new Schema.Setting.Choice(
        "product", "folkways.settings.apiary.product", ResourceLocation.withDefaultNamespace("honey_bottle"),
        List.of(ResourceLocation.withDefaultNamespace("honey_bottle"), ResourceLocation.withDefaultNamespace("honeycomb")),
        ResourceLocation.withDefaultNamespace("honey_bottle"));

    public static final ResourceLocation HERDING =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "herding");

    public static final String QUICK_HANDS = "herding_quick_hands";

    public static final TagKey<Item> EXTRA_PRODUCTS =
        TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "husbandry_products"));

    public static final String BUTCHER = "herding_butcher";

    public static final String FLEECE = "herding_fleece";
    public static final String BREEDER = "herding_breeder";
    public static final String NURTURE = "herding_nurture";
    public static final Stat CARCASS_YIELD = stat("carcass_yield", 1);
    public static final Stat EXTRA_WOOL = stat("extra_wool", 3);
    public static final Stat TWINS = stat("twins", 1);
    public static final Stat BABY_GROWTH = stat("baby_growth", 1);

    private static Stat stat(String name, double max) {
        return new Stat(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", name), 0, 0, max);
    }

    public static final Schema.Setting ANIMAL = new Schema.Setting.Choice(
        "animal",
        "folkways.settings.pasture.animal",
        ResourceLocation.withDefaultNamespace("cow_spawn_egg"),
        Livestock.types(),
        Livestock.COW.type());

    public static final Schema.Setting TARGET = new Schema.Setting.Count(
        "target",
        "folkways.settings.pasture.target",
        ResourceLocation.withDefaultNamespace("wheat"),
        0, 64, 4);

    public static final Schema.Setting SHEAR = new Schema.Setting.Flag(
        "shear",
        "folkways.settings.pasture.shear",
        ResourceLocation.withDefaultNamespace("shears"),
        true);

    private static final VocationSpec VOCATION =
        new VocationSpec(HERDING, List.of(
                new Perk(QUICK_HANDS, 3, Perk.Grant.haste(HERDING, FolkwaysVanillaConfig::herdingHaste)),
                new Perk(BUTCHER, 3, Perk.Grant.added(CARCASS_YIELD, () -> List.of(.15, .3, .5))),
                new Perk(FLEECE, 3, Perk.Grant.added(EXTRA_WOOL, () -> List.of(.5, 1, 1.5))),
                new Perk(BREEDER, 3, Perk.Grant.added(TWINS, () -> List.of(.05, .1, .2))),
                new Perk(NURTURE, 3, Perk.Grant.added(BABY_GROWTH, () -> List.of(.1, .2, .3)))),
            List.of(ItemSpec.of(ResourceLocation.withDefaultNamespace("shears"))));

    private static final Workload.Haste HASTE = Workload.Haste.of(HERDING);

    public static double haste(Worker who) {
        return HASTE.of(who);
    }

    public static void declare(Declaring declaring) {
        declaring.vocation(VOCATION.ordered(200).grouped(VocationGroup.GATHERING));
        declaring.colony(ID, scope -> {
            scope.activeWhileHeld(PASTURE, APIARY);
            PasturePresence state = new PasturePresence(scope.colony());
            scope.share(state);
            scope.tick(state::tick);
            scope.closed(state::closed);
        });
    }

    public static void enroll(Registering registering) {
        registering.holding(PASTURE,
            colony -> colony.service(ID, PasturePresence.class).map(HoldingKind.class::cast));
        registering.holding(APIARY,
            colony -> colony.service(ID, PasturePresence.class).map(HoldingKind.class::cast));
        registering.enrollment(ID, new Enrollment(List.of(pen(),
            new Delegation(APIARY, new Shape.Volume(FolkwaysVanillaConfig.maxPastureCells()),
                new Schema(List.of(PRODUCT)), ResourceLocation.withDefaultNamespace("beehive")).in(Category.FOOD)),
            Schema.none()));
    }

    public static Vocation trade() {
        return Vocations.required(HERDING);
    }

    private static Delegation pen() {
        return new Delegation(PASTURE, new Shape.Volume(FolkwaysVanillaConfig.maxPastureCells()),
            new Schema(List.of(ANIMAL, TARGET, SHEAR)), ResourceLocation.withDefaultNamespace("lead")).in(Category.FOOD);
    }
}
