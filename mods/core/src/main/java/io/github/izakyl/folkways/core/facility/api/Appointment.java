package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.work.api.Tenure;
import io.github.izakyl.folkways.core.work.api.Urge;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;

/**
 * A post meant for one resident, who takes it without going through the plan. The rank decides against which needs and
 * orders they hold it: only one outranking it takes them away.
 */
public record Appointment(ResourceLocation id, Supplier<Tenure> take, Urge.Priority priority, double weight,
                          Urge.Hours hours) {

    /** Gives way to any need. */
    public static final double LOWEST = 0.0;

    public boolean outranks(Urge urge) {
        return urge.priority() != priority ? urge.priority().compareTo(priority) < 0 : weight > urge.weight();
    }

    public boolean yieldsTo(Urge urge) {
        return urge.priority() != priority ? urge.priority().compareTo(priority) > 0 : urge.weight() > weight;
    }
}
