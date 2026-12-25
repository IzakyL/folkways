package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Goods in a resident's pack that belong to work with a ledger of its own, such as a batch taken over from a storage
 * network. The planner claims them for that work as it claims goods for the work it lays out itself. Claims are not
 * saved, so the ledger is what restores them after a reload.
 */
public final class PackPlans {

    /** `count` goods in the pack for the work `owner`. */
    public record Planned(UUID owner, ItemSpec goods, long count) {
    }

    @FunctionalInterface
    public interface Rule {
        List<Planned> planned(Colony colony, Body body);
    }

    private static final List<Rule> RULES = new CopyOnWriteArrayList<>();

    private PackPlans() {
    }

    public static void add(Rule rule) {
        RULES.add(Objects.requireNonNull(rule));
    }

    public static List<Planned> of(Colony colony, Body body) {
        List<Planned> planned = new ArrayList<>();
        for (Rule rule : RULES) {
            planned.addAll(rule.planned(colony, body));
        }
        return List.copyOf(planned);
    }
}
