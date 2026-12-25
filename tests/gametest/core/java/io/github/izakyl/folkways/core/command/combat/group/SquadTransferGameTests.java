package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.command.api.CrewSelection;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Orders belong to residents: they outlive a replaced entity, and end in a hold where a transfer sets it down. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SquadTransferGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SquadTransferGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 900)
    public static void anOrderOutlivesTheEntityThatReceivedIt(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(2);
        UnitGroup squad = scene.groups.form(people);
        scene.groups.commandSelectionPoints(people, List.of(scene.at(19, 10)), -1, false);
        Body leaving = people.getFirst();
        var order = scene.commands.current(leaving.id()).orElseThrow();
        var destination = order.destination();
        AtomicReference<CompoundTag> saved = new AtomicReference<>();
        AtomicReference<Body> returned = new AtomicReference<>();
        helper.startSequence()
            .thenIdle(20)
            .thenExecute(() -> saved.set(scene.unload(leaving)))
            .thenIdle(60)
            .thenExecute(() -> {
                helper.assertTrue(scene.commands.current(leaving.id()).orElse(null) == order,
                    "the order waits while the resident is unloaded");
                returned.set(scene.reload(saved.get()));
                helper.assertTrue(returned.get().mob() != leaving.mob(), "another entity stands in for the resident");
            })
            .thenIdle(5)
            .thenExecute(() -> helper.assertTrue(
                scene.commands.current(leaving.id()).orElse(null) == order && order.destination().equals(destination),
                "the same order goes on in the new entity"))
            .thenWaitUntil(() -> helper.assertTrue(
                returned.get().mob().blockPosition().closerThan(scene.at(19, 10).cell(), 4)
                    && squad.phase() == UnitGroup.Phase.HOLDING && squad.failedMembers().isEmpty(),
                "the resident completes the original move"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 900)
    public static void aMemberSentToAnotherDimensionHoldsThereWhileTheRestCarryOn(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(2);
        UnitGroup squad = scene.groups.form(people);
        scene.groups.commandSelectionPoints(people, List.of(scene.at(19, 10)), -1, false);
        var command = squad.commandId().orElseThrow();
        Body staying = people.getLast();
        AtomicReference<Body> sent = new AtomicReference<>();
        helper.startSequence()
            .thenIdle(10)
            .thenExecute(() -> sent.set(scene.transfer(people.getFirst(), 5, 5)))
            .thenWaitUntil(() -> holds(helper, scene, sent.get(), sent.get().mob().blockPosition()))
            .thenWaitUntil(() -> helper.assertTrue(
                staying.mob().blockPosition().closerThan(scene.at(19, 10).cell(), 4)
                    && squad.phase() == UnitGroup.Phase.HOLDING,
                "the member left behind still completes the move"))
            .thenExecute(() -> {
                helper.assertTrue(squad.members().size() == 2 && squad.failedMembers().isEmpty()
                    && squad.commandId().orElseThrow().equals(command), "one squad and one command throughout");
                scene.groups.commandSelectionPoints(List.of(staying), List.of(scene.at(12, 10)), -1, false);
                helper.assertTrue(scene.groups.ofResident(staying.id()).orElseThrow() == squad
                    && squad.members().size() == 2, "ordering the half that is here does not split the squad");
            })
            .thenIdle(5)
            .thenExecute(() -> holds(helper, scene, sent.get(), sent.get().mob().blockPosition()))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void aSquadWithoutOrdersHoldsWhereATransferSetsItDown(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(2);
        UnitGroup squad = scene.groups.form(people);
        AtomicReference<List<Body>> sent = new AtomicReference<>();
        helper.startSequence()
            .thenIdle(5)
            .thenExecute(() -> {
                helper.assertTrue(squad.commandId().isEmpty(), "forming a squad gives no order");
                sent.set(List.of(scene.transfer(people.getFirst(), 4, 4), scene.transfer(people.getLast(), 8, 8)));
            })
            .thenWaitUntil(() -> sent.get().forEach(body -> holds(helper, scene, body, body.mob().blockPosition())))
            .thenExecute(() -> helper.assertTrue(
                scene.groups.ofResident(people.getFirst().id()).orElseThrow() == squad && squad.members().size() == 2,
                "the squad arrives as itself"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 900)
    public static void anAddOnNamesTheLandingWithoutAVehicleProvider(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(3);
        UnitGroup squad = scene.groups.form(people.subList(0, 2));
        WorldPos landing = WorldPos.of(scene.nether.level, BlockPos.containing(scene.nether.at(12, 12)));
        AtomicReference<List<Body>> sent = new AtomicReference<>();
        helper.startSequence()
            .thenIdle(5)
            .thenExecute(() -> {
                CrewSelection.arriving(scene.colony, people.stream().map(Body::id).toList(), landing);
                sent.set(people.stream().map(body -> scene.transfer(body, 3, 3 + people.indexOf(body) * 2)).toList());
            })
            .thenWaitUntil(() -> {
                Set<BlockPos> cells = new HashSet<>();
                for (Body body : sent.get().subList(0, 2)) {
                    helper.assertTrue(body.mob().blockPosition().closerThan(landing.cell(), 4.5),
                        "each member goes to the landing; at " + body.mob().blockPosition()
                            + " for " + landing.cell() + " " + scene.commands.current(body.id())
                                .map(order -> order.mode() + "/" + order.status() + " to " + order.destination()));
                    holds(helper, scene, body, body.mob().blockPosition());
                    cells.add(body.mob().blockPosition());
                }
                helper.assertValueEqual(cells.size(), 2, "each on ground of its own");
            })
            .thenExecute(() -> {
                helper.assertTrue(squad.members().size() == 2, "the squad arrives as itself");
                helper.assertTrue(scene.commands.current(people.getLast().id()).isEmpty()
                    && scene.groups.ofResident(people.getLast().id()).isEmpty(),
                    "a resident without a squad gets no order");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void deathStillEndsAnOrder(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        Body body = scene.people(1).getFirst();
        scene.groups.commandSelectionPoints(List.of(body), List.of(scene.at(19, 10)), -1, false);
        var order = scene.commands.current(body.id()).orElseThrow();
        body.mob().kill();
        body.mob().remove(Entity.RemovalReason.KILLED);
        helper.assertTrue(order.status() == ResidentCommands.Status.RELEASED
            && scene.commands.current(body.id()).isEmpty(), "a dead resident keeps no order");
        helper.succeed();
    }

    private static void holds(GameTestHelper helper, SquadScene scene, Body body, BlockPos at) {
        var order = scene.commands.current(body.id());
        helper.assertTrue(order.filter(held -> held.mode() == ResidentCommands.Mode.HOLD
            && held.status() == ResidentCommands.Status.HOLDING
            && held.destination().in(body.mob().level()) && held.destination().cell().closerThan(at, 1.5)).isPresent(),
            "the member holds where it arrived; at=" + at + " order=" + order.map(held ->
                held.mode() + "/" + held.status() + "/" + held.destination())
                + " squad=" + scene.groups.ofResident(body.id()).map(squad -> squad.commandKind() + "/" + squad.phase()
                    + "/" + squad.endReason() + "/failed " + squad.failedMembers()));
    }
}
