package io.github.izakyl.folkways.vanilla.orders;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public final class OrdersContent {

    public static final ResourceLocation ID =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "orders");

    static final Schema.Setting ITEM = Schema.Setting.Items.one(
        "item", "folkways.panel.orders.item",
        ResourceLocation.withDefaultNamespace("chest"));

    static final Schema.Setting LOW = new Schema.Setting.Count(
        "low", "folkways.panel.orders.low",
        ResourceLocation.withDefaultNamespace("hopper"),
        0, Order.MAX_COUNT, 0);

    static final Schema.Setting COUNT = new Schema.Setting.Count(
        "count", "folkways.panel.orders.count",
        ResourceLocation.withDefaultNamespace("comparator"),
        0, Order.MAX_COUNT, 0);

    static final Schema.Setting FILTER = new Schema.Setting.Items(
        "filter", "folkways.panel.orders.filter.items",
        ResourceLocation.withDefaultNamespace("hopper"), List.of());

    static final Schema DRAFT = new Schema(List.of(ITEM, LOW, COUNT));

    public static void declare(Declaring declaring) {
        declaring.colony(ID, scope -> {
            scope.activeWhileKept(ID, OrdersPresence::hasOrders);
            OrdersPresence state = new OrdersPresence(scope.colony());
            scope.share(state);
            scope.tick(state::tick);
            scope.closed(state::closed);
        });
    }

    public static void enroll(Registering registering) {
        registering.holding(WaresContent.STORE, colony -> colony.service(ID, OrdersPresence.class).map(state -> state));
        registering.panel(ID, colony -> colony.service(ID, OrdersPresence.class).map(state -> state));
    }

}
