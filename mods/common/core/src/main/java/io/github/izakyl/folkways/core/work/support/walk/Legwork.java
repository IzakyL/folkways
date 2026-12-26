package io.github.izakyl.folkways.core.work.support.walk;

import io.github.izakyl.folkways.core.resident.api.Doings;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;

/** What walking means to the doing it serves: the trade it practises, and whether every step must be walked. */
public final class Legwork {

    private static final Map<ResourceLocation, ResourceLocation> TRADES = new ConcurrentHashMap<>(Map.of(
        Doings.FETCHING, Vocations.HAULING,
        Doings.STOWING, Vocations.HAULING,
        Doings.PICKING_UP, Vocations.HAULING));

    private static final Set<ResourceLocation> WALKED = ConcurrentHashMap.newKeySet();

    private Legwork() {
    }

    /** Walking for this doing gains experience in the trade. */
    public static void practises(ResourceLocation doing, ResourceLocation trade) {
        TRADES.put(doing, trade);
    }

    /** A resident doing this is never relocated inside a closed work area when its walk fails. */
    public static void walkThroughout(ResourceLocation doing) {
        WALKED.add(doing);
    }

    static Optional<ResourceLocation> trade(ResourceLocation doing) {
        return Optional.ofNullable(TRADES.get(doing));
    }

    static boolean walkedThroughout(ResourceLocation doing) {
        return WALKED.contains(doing);
    }
}
