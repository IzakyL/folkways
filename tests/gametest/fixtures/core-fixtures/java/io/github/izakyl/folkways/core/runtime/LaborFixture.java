package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.plan.internal.Diagnosis;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Placement;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;

/** Explicit simulation for integration tests: the normal server hook skips labour in GameTestServer. */
public final class LaborFixture implements AutoCloseable {

    private final ColonyData colony;
    private final ServerLevel level;
    private ColonyLabor labor;

    public LaborFixture(Colony colony, ServerLevel level) {
        this.colony = ColonyData.find(level.getServer(), colony.id()).orElseThrow();
        this.level = level;
        labor = new ColonyLabor(this.colony, level.dimension());
    }

    public void tick() {
        unclocked(level, () -> {
            ColonyWays.advance(colony, level);
            // Relocating a colony closes its labor listener. Rebuild it as the server hook does.
            labor = labor.reconcile();
            labor.run(level, Lanes.INLINE);
        });
    }

    /**
     * Runs a piece of labour with the day clock switched off. A schedule is read against a day clock, and a
     * GameTest world shares one clock with every other test, so a simulation that is about labour itself rather
     * than about the hour it runs at would otherwise be gated by a slot it never asked for. The hour stays where
     * the world put it, and the rule is back before this returns, so no other test ever sees it changed.
     */
    public static void unclocked(ServerLevel level, Runnable body) {
        GameRules.BooleanValue daylight = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
        boolean was = daylight.get();
        daylight.set(false, level.getServer());
        try {
            body.run();
        } finally {
            daylight.set(was, level.getServer());
        }
    }

    /** One labour pass with the day clock switched off, for a caller whose labour is not a final local. */
    public static void runUnclocked(ServerLevel level, ColonyLabor labor, Lanes lanes) {
        unclocked(level, () -> labor.run(level, lanes));
    }

    // Why the last plan left work unassigned or short.
    public Diagnosis diagnosis() {
        return labor.diagnosis();
    }

    public LaborCensus census() {
        return labor.census(level);
    }

    public List<Node> route(Body body) {
        return labor.hands(body, Placement.NOWHERE).route();
    }

    public void close() {
        labor.close();
        ColonyWays.forget(colony.colonyId(), level.dimension());
    }
}
