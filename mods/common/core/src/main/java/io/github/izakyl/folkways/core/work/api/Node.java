package io.github.izakyl.folkways.core.work.api;

import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.world.api.Stances;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

public interface Node extends WorkAction {

    @Override
    NodeSpec spec();

    // Inputs exposed by a workshop's material recipe. Operating supplies omitted here remain colony needs;
    // refinement separates them into their own nodes before external service binds the work.
    default List<Need> recipeInputs() {
        return spec().needs();
    }

    // An enclosing work area may accept arrival before the planned stance is reached.
    default boolean arrived(ServerLevel level, Body body, Stances positions, boolean atStance) {
        return atStance;
    }

    /** Optional presentation-only hand override, refreshed throughout approach and work. */
    default Optional<ItemStack> heldPresentation(Worker worker) {
        return Optional.empty();
    }

    default WorkHolding acquire(HoldingContext context) {
        return context.holdings().standard(context, this);
    }

    // Additional pack space beyond outputs already promised as carried or placed in a store. Nodes which estimate
    // their entire native output may deduct those promises; additive estimates, such as crafting remainders,
    // stay additive.
    default List<Amount> planningLeaves(List<Amount> promised) {
        return spec().leaves();
    }

    // Products may already be in the worker's pack while the node is still working.
    default boolean producesBeforeSettlement() {
        return false;
    }

    default Optional<UUID> worker() {
        return Optional.empty();
    }

    /** Concrete stock drawn directly by a workshop node. */
    record StockDraw(Stash source, Amount goods) {
    }

    default Optional<StockDraw> stockDraw() {
        return Optional.empty();
    }

    default Optional<RefusalKind> planned(ServerLevel level) {
        return Optional.empty();
    }

    // An owner can fail this placement when its resources disappear. The callback is server-thread only and
    // expires when the node leaves the runtime.
    default Optional<RefusalKind> planned(ServerLevel level, Consumer<RefusalKind> fail) {
        return planned(level);
    }

    // A reusable input already owned but temporarily unavailable must not trigger another manufacture.
    default boolean permitsProduction(io.github.izakyl.folkways.core.item.api.ItemSpec input) {
        return true;
    }

    default boolean acceptsInput(Stash from) {
        return true;
    }

    // Whether all this does is have its own worker give back to the colony what it carries: the one kind of work a
    // resident off duty still does.
    default boolean putsAway() {
        return false;
    }

    default boolean replannable() {
        return false;
    }

    // Whether starting this work can retain the resident's mount.
    default boolean mountedWork() {
        return false;
    }

    // Whether work can start now, possibly with an estimate in game ticks when it must wait.
    default Readiness readiness(ServerLevel level) {
        return Readiness.READY;
    }

    // Work that goes on in the same wind-up as the work just done, like reaching into the same store again. The
    // plan still sees each node as its own step; the worker only winds up for the first of such a run.
    default boolean joins(Node done) {
        return false;
    }

    // A pure hint: querying batching must not reserve resources or poll work readiness.
    default Optional<WorkBatch> batch(Body body) {
        return Optional.empty();
    }

    default boolean settled(ServerLevel level) {
        return true;
    }

    default void released(ServerLevel level, Worker who, Ending how) {
    }

    default void changed(ServerLevel level, NodeState state) {
    }

    default void ended(ServerLevel level, Ending how) {
    }

    // Fallback for native state without a complete change notification. Observed once per labor cycle.
    default Optional<RefusalKind> refusal(ServerLevel level) {
        return Optional.empty();
    }

    // Asked when the node's work fails, whether by its commit, its refusal or the worker's: the owner says whether
    // the node fails, or waits and is tried again.
    default Recourse failing(ServerLevel level, RefusalKind why) {
        return Recourse.FAIL;
    }

    // Asked by the plan, off the server thread, when work this node was asked to come after ends without being done.
    // An order is a need of its own: what comes after work that was not done fails with it, unless its owner says
    // the order was only a turn to take.
    default Unmet unmet(UUID before, Ending how) {
        return Unmet.FAIL;
    }

    default UUID id() {
        return spec().id();
    }
}
