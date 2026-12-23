package io.github.izakyl.folkways.core.effect.perk;

import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.effect.perk.Perk.Grant;
import java.util.List;

/** The shared perk library: four habits drawn beside the global pool at the same milestones. */
public final class PerkLibrary {

    public static final String TIRELESS = "global_tireless";
    public static final String NIGHT_OWL = "global_night_owl";
    public static final String EARLY_BIRD = "global_early_bird";
    public static final String VIGOROUS = "global_vigorous";

    // Times the rested mood a completed night grants.
    private static final List<Double> REST_BY_RANK = List.of(1.25, 1.50, 2.00);

    private PerkLibrary() {
    }

    public static void install() {
        PerkPool.library(
            new Perk(TIRELESS, 3, Grant.multiplied(Stats.REST_RATE, () -> REST_BY_RANK)),
            new Perk(NIGHT_OWL, 1, Grant.flag(Stats.NIGHT_OWL)),
            new Perk(EARLY_BIRD, 1, Grant.flag(Stats.EARLY_BIRD)),
            new Perk(VIGOROUS, 1, Grant.flag(Stats.VIGOROUS)));
    }
}
