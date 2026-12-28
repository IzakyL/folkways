package io.github.izakyl.folkways.core.travel.internal.graph;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.inventory.internal.Stands;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.internal.PlanningFixture;
import io.github.izakyl.folkways.core.plan.internal.Situation;
import io.github.izakyl.folkways.core.plan.internal.Stock;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stand;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IslandPlanningGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(IslandPlanningGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void homeHaulerOnlyServesItsOwnIsland(GameTestHelper helper) {
        PlanningFixture fixture = new PlanningFixture(helper);
        WorldPos home = fixture.source;
        WorldPos target = fixture.target;
        WorldPos remote = target.at(target.cell().south(2));
        WorldPos away = home.at(home.cell().south(2));
        Waypoints net = new Waypoints();
        path(net, home, target);
        path(net, remote, away);

        // Both islands have been explored, but only the home resident is available to haul.
        var resident = fixture.worker.resident();
        Sort sort = new Sort(resident.routeKind(), new Bulk(1, 2));
        WayGraph ways = new WayGraph(Map.of(resident.routeKind(), sort),
            Map.of(new Tract(sort, home.realm()), net.freeze(1)), List.of(),
            Map.of(sort, List.of(home, remote)), new Asked(), new Trodden(), List.of(), 1);
        helper.assertTrue(ways.island(home) != null && ways.island(remote) != null
                && !ways.island(home).equals(ways.island(remote)),
            "the two paths must be separate known islands");
        Stands.Builder stands = Stands.building();
        for (WorldPos cell : List.of(home, target, remote, away)) {
            stands.container(new Stash(cell), Set.of(new Stand(cell)));
        }
        Stock stock = new Stock(List.of(
            new Stock.Holding(new Stash(remote), new ItemStack(Items.BREAD, 2)),
            new Stock.Holding(new Stash(home), new ItemStack(Items.BREAD))),
            Map.of(new Stash(target), 27, new Stash(away), 27));
        Situation situation = new Situation(ways, stock, List.of(), stands.done());
        var local = delivery(target);
        var distant = delivery(away);
        var solver = new PlanningFixture.Rounds();
        var goals = List.of(distant.goals().getFirst(), local.goals().getFirst());
        for (int tick : List.of(1, 21, 41)) {
            var plan = solver.solve(situation, fixture.crew, goals, List.of(), tick);
            var tour = plan.schedule().tours().get(resident.id());
            helper.assertTrue(tour != null, "the home delivery must have a hauler");
            var visits = tour.nodes().stream().map(id -> plan.weave().vertices().get(id).spec().site().where())
                .toList();
            helper.assertTrue(visits.equals(List.of(home, target)),
                "the hauler must skip both the closer remote store and the remote delivery: " + visits);
        }
        solver.closed();
        helper.succeed();
    }

    // A gun is fired from its seat, and the firing agreed wherever its worker is. Both have the gun's own cell for a
    // site, which nobody walks to and which may be explored as an island by itself.
    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void workWithoutFootingsNeedsNoWayToItsSite(GameTestHelper helper) {
        PlanningFixture fixture = new PlanningFixture(helper);
        WorldPos home = fixture.source;
        WorldPos site = fixture.target.at(fixture.target.cell().south(2));
        Waypoints net = new Waypoints();
        path(net, home, fixture.target);
        net.pin(site.cell().asLong(), 0);
        var resident = fixture.worker.resident();
        Sort sort = new Sort(resident.routeKind(), new Bulk(1, 2));
        WayGraph ways = new WayGraph(Map.of(resident.routeKind(), sort),
            Map.of(new Tract(sort, home.realm()), net.freeze(1)), List.of(),
            Map.of(sort, List.of(home, site)), new Asked(), new Trodden(), List.of(), 1);
        helper.assertTrue(ways.island(home) != null && ways.island(site) != null
            && !ways.island(home).equals(ways.island(site)), "the site must be a known island of its own");
        Situation situation = new Situation(ways, new Stock(List.of(), Map.of()), List.of(), Stands.building().done());
        for (Stances stances : List.of(Stances.WHEREVER, new Stances.Seat(UUID.randomUUID(), 0))) {
            NodeSpec spec = NodeSpec.of(UUID.randomUUID(), PlanningFixture.Rounds.OWNER, new WorkSite.AtBlock(site),
                stances, Workload.Once.of(0)).done();
            Node work = new Node() {
                @Override
                public NodeSpec spec() {
                    return spec;
                }

                @Override
                public Outcome commit(ServerLevel level, Worker who) {
                    return Outcome.done();
                }
            };
            var solver = new PlanningFixture.Rounds();
            for (int tick : List.of(1, 21, 41)) {
                var plan = solver.solve(situation, fixture.crew, List.of(Grown.of(work)), List.of(), tick);
                var tour = plan.schedule().tours().get(resident.id());
                helper.assertTrue(tour != null && tour.nodes().contains(spec.id()),
                    "the worker must take work without footings: " + stances);
            }
            solver.closed();
        }
        helper.succeed();
    }

    private static PlanningFixture.Owed delivery(WorldPos at) {
        return new PlanningFixture.Owed(new WorkSite.AtBlock(at), Stances.at(at), ItemSpec.of(Items.BREAD), 1);
    }

    private static void path(Waypoints net, WorldPos from, WorldPos to) {
        int a = net.pin(from.cell().asLong(), 0);
        int b = net.pin(to.cell().asLong(), 0);
        net.link(a, b, 24, 0);
        net.link(b, a, 24, 0);
    }
}
