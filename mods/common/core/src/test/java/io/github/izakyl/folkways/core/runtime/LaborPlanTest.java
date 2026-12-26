package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.plan.internal.Asks;
import io.github.izakyl.folkways.core.plan.internal.Crew;
import io.github.izakyl.folkways.core.plan.internal.Message;
import io.github.izakyl.folkways.core.plan.internal.Planner;
import io.github.izakyl.folkways.core.plan.internal.WeaveDelta;
import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import java.util.List;
import java.util.UUID;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class LaborPlanTest {

    @Test
    public void historyKeepsTaskWorkerAndFailureAcrossRounds() {
        var colony = new ColonyData();
        var plan = new LaborPlan(colony);
        UUID task = UUID.randomUUID();
        UUID worker = UUID.randomUUID();
        var woven = new Planner.Woven(WeaveDelta.NONE, new Crew(List.of()), null, false,
            List.of(), List.of(), List.of(), Asks.NONE, new Planner.Timing(0, 0), 0);
        // Keep the dimension unset so this test needs no Minecraft registry bootstrap.
        plan.woven(List.of(new Message.Started(task, worker)), woven, 1, null);
        plan.woven(List.of(new Message.Failed(task, LaborRefusal.GOODS_GONE), new Message.Idle(worker)),
            woven, 5, null);
        assertEquals(List.of(
            new LaborPlan.Event(LaborPlan.Type.STARTED, task, worker, null, 1, null),
            new LaborPlan.Event(LaborPlan.Type.FAILED, task, null, LaborRefusal.GOODS_GONE, 5, null),
            new LaborPlan.Event(LaborPlan.Type.IDLE, null, worker, null, 5, null)
        ), new LaborPlan(colony).events());
        assertEquals(2, plan.rounds());
    }
}
