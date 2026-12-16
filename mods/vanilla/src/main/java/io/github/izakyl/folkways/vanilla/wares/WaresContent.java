package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.effect.Modifier;
import io.github.izakyl.folkways.core.effect.Stat;
import io.github.izakyl.folkways.core.effect.perk.Perk;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public final class WaresContent {

    public static final ResourceLocation LOADING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "loading");

    public static final ResourceLocation UNLOADING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "unloading");

    public static final ResourceLocation CLEARING_STATION = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "clearing_station");

    public static final ResourceLocation FUELING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "fueling");

    public static final ResourceLocation ID =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "wares");

    public static final ResourceLocation STORE =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "store");

    public static final ResourceLocation STATION =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "station");

    public static final ResourceLocation CRAFTING =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "crafting");
    public static final String QUICK_HANDS = "crafting_quick_hands";

    public static final Schema.Setting FUEL = new Schema.Setting.Items(
        "fuel",
        "folkways.settings.fuel",
        ResourceLocation.withDefaultNamespace("coal"),
        List.of(ItemFilter.item(ResourceLocation.withDefaultNamespace("coal")),
            ItemFilter.item(ResourceLocation.withDefaultNamespace("charcoal"))));

    public static final Stat BATCH = stat("crafting_batch", 1, 8);
    public static final Stat REFUND = stat("crafting_refund", 0, 1);
    public static final Stat BYPRODUCT = stat("crafting_byproduct", 0, 1);
    public static final Stat FURNACE = stat("crafting_furnace", 0, 1);

    private static Stat stat(String name, double base, double max) {
        return new Stat(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", name), base, 0, max);
    }

    private static double value(int rank, double first, double second, double third) {
        return new double[] {first, second, third}[rank - 1];
    }

    private static final VocationSpec VOCATION =
        new VocationSpec(CRAFTING, List.of(
            new Perk(QUICK_HANDS, 3, Perk.Grant.haste(CRAFTING, () -> List.of(1 / 1.15, 1 / 1.3, 1 / 1.5))),
            new Perk("crafting_batch", 3, rank -> List.of(Modifier.add(BATCH, value(rank, 1, 2, 3)))),
            new Perk("crafting_frugal", 3, rank -> List.of(Modifier.add(REFUND, value(rank, .05, .1, .15)))),
            new Perk("crafting_byproducts", 3, rank -> List.of(Modifier.add(BYPRODUCT, value(rank, .1, .2, .3)))),
            new Perk("crafting_furnace", 3, rank -> List.of(Modifier.add(FURNACE, value(rank, .1, .2, .3))))));

    private static final Workload.Haste HASTE = Workload.Haste.of(CRAFTING);

    public static double haste(Worker who) {
        return HASTE.of(who);
    }

    public static void declare(Declaring declaring) {
        declaring.vocation(VOCATION.ordered(100).grouped(VocationGroup.PROCESSING));
        Stations.declare();
        declaring.refinement(Smelt.SMELTING);
        declaring.colony(ID, scope -> {
            scope.activeWhileHeld(STORE, STATION);
            CraftRecipes recipes = new CraftRecipes(scope.server());
            scope.closed(why -> recipes.closed());
            WaresPresence state = new WaresPresence(scope.colony(), recipes);
            scope.share(state);
            scope.tick(state::tick);
            scope.closed(state::closed);
            scope.watch(STORE, new StorePresence(scope.colony(), scope.server()));
        });
    }

    public static void enroll(Registering registering) {
        registering.ghostSource(ID, colony -> colony.service(ID, WaresPresence.class).map(value -> value));
        for (ResourceLocation delegation : List.of(STORE, STATION)) {
            registering.holding(delegation, colony -> colony.service(ID, WaresPresence.class).map(state -> state));
        }
        registering.enrollment(ID, new Enrollment(
            List.of(new Delegation(STATION, new Shape.Block(Stations::isStation),
                ResourceLocation.withDefaultNamespace("crafting_table")),
                new Delegation(STORE, Shape.Block.fallback(
                    StoreAccess::candidate, Containers::chestAnchor), ResourceLocation.withDefaultNamespace("chest"))),
            new Schema(List.of(FUEL))));
    }

    public static Vocation trade() {
        return Vocations.required(CRAFTING);
    }

}
