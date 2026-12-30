package io.github.izakyl.folkways.core.work.api;

import java.util.Optional;
import java.util.UUID;

/**
 * A resident's own receipt for supplies, such as fitting a part when it arrives. Submit one node on the resident
 * with a single need and no predecessors. Outside squad control the planner handles it as ordinary work.
 *
 * <p>Under squad control the resident collects up to one stack from a reachable store. The pickup calls
 * {@link #commit} at the store with the actual goods in {@link Worker#supplied()}. Return any unused goods in
 * {@link Outcome.Done#unused()}. A successful pickup ends the request even if only part of the need was met;
 * its owner asks again for any outstanding deficit. For a plain pack refill use
 * {@link io.github.izakyl.folkways.core.plan.api.Delivery} instead.
 */
public interface PersonalSupply extends Node {

    @Override
    default Optional<UUID> worker() {
        return spec().site() instanceof WorkSite.AtEntity site ? Optional.of(site.entity()) : Optional.empty();
    }
}
