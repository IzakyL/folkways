package io.github.izakyl.folkways.core.work.internal;

import io.github.izakyl.folkways.core.work.api.Disposition;
import io.github.izakyl.folkways.core.work.api.HoldingContext;
import io.github.izakyl.folkways.core.work.api.HoldingStep;
import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Placement;
import io.github.izakyl.folkways.core.work.api.PreemptReason;
import io.github.izakyl.folkways.core.work.api.SoftPreempt;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.WorkHolding;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Reach the planned stance before asking the node for its own execution.
final class SuppliedHolding implements WorkHolding {

    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-labor");
    private final Node node;
    private final Approach approach;
    private final boolean joining;
    private WorkHolding holding;
    private HoldingStep result;
    private boolean presenting;

    SuppliedHolding(Node node, Placement placement, HoldingContext context) {
        this.node = node;
        approach = new Approach(node, placement, context);
        this.joining = context.joining() && approach.arrived();
        present(context);
    }

    boolean travelling() {
        return holding == null && approach.travelling();
    }

    @Override
    public Optional<String> debugStage() {
        return holding == null ? Optional.of("approaching") : holding.debugStage();
    }

    @Override
    public HoldingStep tick(HoldingContext context) {
        if (result != null) {
            return result;
        }
        HoldingStep step = advance(context);
        if (step instanceof HoldingStep.Done || step instanceof HoldingStep.Failed) {
            result = step;
            approach.rise(context);
            clearPresentation(context);
        } else if (step instanceof HoldingStep.Running) {
            present(context);
        }
        return step;
    }

    private HoldingStep advance(HoldingContext context) {
        if (holding == null) {
            HoldingStep step = approach.tick(context);
            if (!(step instanceof HoldingStep.Yielded) || !approach.arrived() || approach.released()) {
                return step;
            }
            try {
                context.body().locomotion().stand(context.body().mob(),
                    node.mountedWork() || node.spec().stances() instanceof Stances.Seat);
                holding = Objects.requireNonNull(node.acquire(new HoldingContext(context.level(), context.body(),
                    context.worker(), context.actions(), context.settlement(), context.holdings(), joining)));
            } catch (RuntimeException | LinkageError broken) {
                LOGGER.error("node {} threw acquiring its holding", node.id(), broken);
                return new HoldingStep.Failed(LaborRefusal.WORK_BROKE);
            }
        }
        try {
            return holding.tick(context);
        } catch (RuntimeException | LinkageError broken) {
            LOGGER.error("node {} threw advancing its holding", node.id(), broken);
            return new HoldingStep.Failed(LaborRefusal.WORK_BROKE);
        }
    }

    @Override
    public void requestSoftPreempt(HoldingContext context, SoftPreempt request) {
        execution().requestSoftPreempt(context, request);
    }

    @Override
    public void hardRelease(HoldingContext context, Disposition result, PreemptReason reason) {
        execution().hardRelease(context, result, reason);
        approach.rise(context);
        clearPresentation(context);
    }

    @Override
    public void suspended(HoldingContext context, PreemptReason reason) {
        execution().suspended(context, reason);
        clearPresentation(context);
    }

    @Override
    public void resumed(HoldingContext context) {
        execution().resumed(context);
        present(context);
    }

    private void present(HoldingContext context) {
        node.heldPresentation(context.worker()).ifPresent(stack -> {
            presenting = true;
            context.body().presentHeldItem(stack.copy());
        });
    }

    private void clearPresentation(HoldingContext context) {
        if (presenting) {
            context.body().clearHandPresentation();
            presenting = false;
        }
    }

    private WorkHolding execution() {
        return holding == null ? approach : holding;
    }
}
