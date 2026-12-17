package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.effect.Stat;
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

    public static final ResourceLocation CRAFTING = CraftingTrade.CRAFTING;
    public static final String QUICK_HANDS = CraftingTrade.QUICK_HANDS;

    public static final Schema.Setting FUEL = new Schema.Setting.Items(
        "fuel",
        "folkways.settings.fuel",
        ResourceLocation.withDefaultNamespace("coal"),
        List.of(ItemFilter.item(ResourceLocation.withDefaultNamespace("coal")),
            ItemFilter.item(ResourceLocation.withDefaultNamespace("charcoal"))));

    public static final Stat BATCH = CraftingTrade.BATCH;
    public static final Stat REFUND = CraftingTrade.REFUND;
    public static final Stat BYPRODUCT = CraftingTrade.BYPRODUCT;
    public static final Stat FURNACE = CraftingTrade.FURNACE;

    private static final Workload.Haste HASTE = Workload.Haste.of(CRAFTING);

    public static double haste(Worker who) {
        return HASTE.of(who);
    }

    public static void declare(Declaring declaring) {
        declaring.vocation(CraftingTrade.SPEC.ordered(100).grouped(VocationGroup.PROCESSING));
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
