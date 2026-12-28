package io.github.izakyl.folkways.core.plan.internal;

import io.github.izakyl.folkways.core.inventory.internal.Stands;
import io.github.izakyl.folkways.core.plan.api.Before;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.travel.internal.Faring;
import io.github.izakyl.folkways.core.travel.internal.Journey;
import io.github.izakyl.folkways.core.travel.internal.Ways;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.ToolPolicy;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PlannerTest {

    private static final ResourceLocation OWNER = ResourceLocation.tryBuild("folkways_core", "test");
    private static final WorldPos SITE = new WorldPos(new Realm.Frame(UUID.randomUUID()), BlockPos.ZERO);

    private final Planner planner = new Planner(new Claims(), new Cooldowns());
    private final Scheduler scheduler = new Scheduler();

    private record Task(NodeSpec spec) implements Node {

        Task() {
            this(NodeSpec.of(UUID.randomUUID(), OWNER, new WorkSite.AtBlock(SITE),
                new Stances.Cells(Set.of(SITE)), Workload.Once.of(10)).done());
        }

        @Override
        public Outcome commit(ServerLevel level, Worker who) {
            return Outcome.done();
        }
    }

    private Known crewAtSite() {
        var resident = new Resident(UUID.randomUUID(), OWNER);
        var hand = new Crew.Hand(resident, SITE, 8, 8, 1, List.of(), List.of(), Optional.empty(),
            List.of(), new ToolPolicy(Map.of()));
        var ways = new Ways() {
            @Override
            public Faring journey(Resident who, WorldPos from, Set<WorldPos> goals) {
                return anyoneReaches(goals);
            }

            @Override
            public Faring anyoneReaches(Set<WorldPos> goals) {
                return Faring.yes(Journey.afoot(1, goals));
            }
        };
        var world = new Situation(ways, new Stock(List.of(), Map.of()), List.of(), Stands.NONE);
        return new Known(world, List.of(hand));
    }

    @Test
    public void onlyOwnerCanWithdrawScheduledWork() {
        var known = crewAtSite();
        var task = new Task();
        var work = new Grown(List.of(task), List.of());
        var tours = round(known, 1, Map.of(), new Message.Submitted(OWNER, work));
        var stranger = ResourceLocation.tryBuild("folkways_core", "other");
        tours = round(known, 2, tours, new Message.Withdrawn(stranger, task.id()));
        assertEquals(List.of(task.id()), tours.get(known.hands().get(0).id()).nodes());
        round(known, 3, tours, new Message.Withdrawn(OWNER, task.id()));
        assertEquals(0, scheduler.size());
    }

    @Test
    public void schedulesInDependencyOrderAndRetiresFinishedWork() {
        var known = crewAtSite();
        var hand = known.hands().get(0);
        var first = new Task();
        var second = new Task();
        var work = new Grown(List.of(second, first), List.of(new Before(first.id(), second.id()))).byOneWorker();

        var tours = round(known, 1, Map.of(), new Message.Submitted(OWNER, work));
        assertEquals(List.of(first.id(), second.id()), tours.get(hand.id()).nodes());
        tours = round(known, 12, tours, new Message.Started(first.id(), hand.id()), new Message.Finished(first.id()));
        assertEquals(List.of(second.id()), tours.get(hand.id()).nodes());
        round(known, 23, tours, new Message.Finished(second.id()));
        assertEquals(0, scheduler.size());
    }

    private Map<UUID, Tour> round(Known known, long tick, Map<UUID, Tour> tours, Message... messages) {
        var woven = planner.handle(known, List.of(messages), tick, tours);
        var input = new Scheduler.Input(woven.delta(), woven.crew(), woven.ways(), woven.retry(), tick,
            woven.readyTimes());
        return scheduler.handle(List.of(input)).all();
    }
}
