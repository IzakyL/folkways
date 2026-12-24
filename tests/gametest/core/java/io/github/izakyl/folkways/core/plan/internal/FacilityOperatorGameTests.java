package io.github.izakyl.folkways.core.plan.internal;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.facility.api.Access;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FacilityOperatorGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(FacilityOperatorGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void independentListsAndRefit(GameTestHelper helper) {
        var f = new PlanningFixture(helper);
        var g = new PlanningFixture(helper);
        var a = f.crew.hands().getFirst();
        var b = g.crew.hands().getFirst();
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        var one = work(f).atFacility(first);
        var two = work(f).atFacility(second);
        var unowned = work(f);
        var goals = List.of(one, two, unowned);
        var now = f.situation(new Stock(List.of(), Map.of()), List.of());
        var solver = new PlanningFixture.Rounds();
        try {
            var restricted = operators(Map.of(first, only(a.id())), Map.of(b.id(), only(first)));
            var onlyA = solver.solve(now, crew(restricted, a, b), goals, List.of(), 0);
            helper.assertTrue(takes(onlyA, a.id(), one) && takes(onlyA, a.id(), two),
                "facility list permits A there and does not restrict A elsewhere");
            helper.assertTrue(!takes(onlyA, b.id(), one) && !takes(onlyA, b.id(), two),
                "resident and facility whitelists intersect");
            var onlyB = solver.solve(now, crew(restricted, b), goals, List.of(), 1);
            helper.assertTrue(takes(onlyB, b.id(), unowned), "unowned work is not restricted");
            var openFacility = operators(Map.of(), Map.of(b.id(), only(first)));
            var refit = solver.solve(now, crew(openFacility, b), goals, List.of(), 100);
            helper.assertTrue(takes(refit, b.id(), one) && !takes(refit, b.id(), two),
                "emptying facility list lets B take it while its own list remains");
            var otherStillAllowed = solver.solve(now, crew(openFacility, a), goals, List.of(), 150);
            helper.assertTrue(takes(otherStillAllowed, a.id(), one),
                "B's facility whitelist does not reserve the facility against other residents");
            var open = solver.solve(now, crew(operators(Map.of(), Map.of()), b), goals, List.of(), 200);
            helper.assertTrue(takes(open, b.id(), two), "emptying resident list also permits other facilities");
        } finally {
            solver.closed();
        }
        helper.succeed();
    }

    private static Access only(UUID member) {
        return Access.only(Set.of(member), Set.of());
    }

    private static Operators operators(Map<UUID, Access> facilities, Map<UUID, Access> residents) {
        var ungrouped = new ColonyData().works();
        return new Operators(facilities, residents, ResidentGroups.read(ungrouped), FacilityGroups.read(ungrouped));
    }

    static Crew crew(Operators operators, Crew.Hand... hands) {
        return new Crew(java.util.Arrays.stream(hands).map(hand -> new Crew.Hand(hand.who(), hand.at(),
            hand.packCells(), hand.packCapacity(), hand.pace(), hand.licences(), hand.tools(), hand.holding(),
            hand.cargo(), hand.toolRules(), hand.space(), hand.personalOnly(), operators.permissions(hand.id())))
            .toList());
    }

    static boolean takes(Planned plan, UUID resident, Grown work) {
        var tour = plan.schedule().tours().get(resident);
        return tour != null && tour.nodes().contains(work.nodes().getFirst().id());
    }

    static Grown work(PlanningFixture fixture) {
        NodeSpec spec = NodeSpec.of(UUID.randomUUID(), ResourceLocation.withDefaultNamespace("operator_test"),
            new WorkSite.AtBlock(fixture.source), Stances.WHEREVER, Workload.Once.of(1)).done();
        return Grown.of(new Node() {
            @Override
            public NodeSpec spec() {
                return spec;
            }

            @Override
            public Outcome commit(ServerLevel level, Worker who) {
                return Outcome.done();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void absentFacilitySurvivesReload(GameTestHelper helper) {
        var data = new ColonyData();
        var colony = data.works();
        UUID facility = UUID.randomUUID(), resident = UUID.randomUUID();
        ResourceLocation key = ResourceLocation.fromNamespaceAndPath("folkways_core", "operators");
        CompoundTag tag = Writer.of()
            .children("facilities", List.of(resident), member -> list(facility, member))
            .children("residents", List.of(facility), member -> list(resident, member)).tag();
        colony.keep(key, tag);
        helper.assertTrue(Operations.find(colony, facility).isEmpty(), "facility is not published");
        long revision = colony.keptRevision(key);
        var operators = Operators.read(colony);
        helper.assertTrue(operators.facilities().equals(Map.of(facility, only(resident)))
            && operators.residents().equals(Map.of(resident, only(facility))), "both lists survive");
        helper.assertTrue(Operators.read(colony) == operators && colony.keptRevision(key) == revision,
            "reads reuse the snapshot without writing");
        CompoundTag saved = Reader.of(data.save(new CompoundTag())).child("keeps").orElseThrow()
            .blob(key.toString()).orElseThrow();
        var restored = new ColonyData().works();
        restored.keep(key, saved);
        helper.assertTrue(Operators.read(restored).equals(operators) && restored.kept(key).equals(tag),
            "both lists survive save and reload");
        helper.succeed();
    }

    private static CompoundTag list(UUID scope, UUID member) {
        return Writer.of().uuid("id", scope).flag("limited", true).uuids("members", List.of(member))
            .uuids("groups", List.of()).tag();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void deletedFacilityIsPruned(GameTestHelper helper) {
        deletionPrunes(helper, true);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void departedResidentIsPruned(GameTestHelper helper) {
        deletionPrunes(helper, false);
    }

    private static void deletionPrunes(GameTestHelper helper, boolean facility) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var body = PersonBody.RESIDENT.get().create(level);
        body.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(helper.absolutePos(net.minecraft.core.BlockPos.ZERO)));
        level.addFreshEntity(body);
        try {
            var held = colony.hold(PersonBody.ID, Claimed.Entity.of(body)).orElseThrow();
            var front = ColonyFront.of(colony);
            var zone = front.addZone(level, ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "farm"),
                Set.of(helper.absolutePos(net.minecraft.core.BlockPos.ZERO)), ColonySettings.empty()).orElseThrow();
            UUID resident = body.getUUID();
            helper.assertTrue(Operators.set(colony, zone.id(), true, Optional.of(only(resident))), "facility list saved");
            helper.assertTrue(Operators.set(colony, resident, false, Optional.of(only(zone.id()))), "resident list saved");
            var before = Operators.read(colony);
            if (facility) {
                front.erase(zone.id());
            } else {
                colony.release(held.id(), ClaimRelease.LET_GO);
            }
            var pruned = Operators.read(colony);
            helper.assertTrue((facility ? pruned.facilities() : pruned.residents()).isEmpty()
                && pruned.own(facility ? resident : zone.id(), !facility).orElseThrow().equals(Access.NONE),
                "what is gone loses its own list and leaves the other's, which stays limited");
            helper.assertTrue(!before.permissions(resident).equals(pruned.permissions(resident)),
                "deletion changes the cached permission snapshot");
        } finally {
            ColonyFront.forget(colony.id());
            colony.raze();
            body.discard();
        }
        helper.succeed();
    }
}
