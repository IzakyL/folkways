package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.command.api.SquadOrders;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.command.combat.net.SelectionOrders;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.List;
import java.util.Optional;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SquadOrdersGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SquadOrdersGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void anAddOnCannotTakeAPlayerSelectionOrCancelANewerOrder(GameTestHelper helper) {
        var scene = new SquadScene(helper);
        var people = scene.people(2);
        var colony = scene.colony;
        refused(helper, () -> SquadOrders.form(colony, people));
        helper.assertTrue(scene.groups.ofResident(people.getFirst().id()).isEmpty(), "selection is untouched");
        scene.ownership.clearContext(scene.player);
        var squad = SquadOrders.form(colony, people);
        var move = SquadOrders.move(colony, people, scene.at(12, 10), false);
        var recovered = SquadOrders.find(colony, squad, move.id()).orElseThrow();
        helper.assertTrue(recovered.active() && SquadOrders.idleRoster(colony, squad).isEmpty(),
            "a live command can be found by ID and prevents automatic reissue");
        var patrol = SquadOrders.patrol(colony, people, List.of(scene.at(10, 10), scene.at(14, 10)), 0, true);
        recovered.cancel();
        helper.assertTrue(SquadOrders.find(colony, squad, move.id()).isEmpty()
            && recovered.status().reason() == UnitGroup.EndReason.REPLACED && move.status().equals(recovered.status()),
            "both handles keep the original order's result");
        helper.assertTrue(!move.active() && patrol.active() && patrol.squad().equals(squad),
            "a replaced order cannot release a patrol on the same squad");
        var ground = scene.at(10, 10);
        refused(helper, () -> SquadOrders.move(colony, people, ground.at(ground.cell().above(5)), false));
        helper.assertTrue(patrol.active(), "rejected moves preserve the patrol");
        var stop = SquadOrders.stop(colony, people);
        scene.ownership.select(scene.player, people.stream().map(Body::id).toList());
        helper.assertTrue(SelectionOrders.follow(scene.player, colony.id(), people.stream().map(Body::id).toList(),
            Optional.empty()), "the player can take over");
        stop.cancel();
        var group = scene.groups.group(squad).orElseThrow();
        helper.assertTrue(SquadOrders.find(colony, squad, group.commandId().orElseThrow()).isEmpty(),
            "knowing a player order ID grants no control");
        helper.assertTrue(group.escorts(scene.player.getUUID()),
            "the add-on cannot cancel the player's order");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 250)
    public static void anAddOnCanCheckArrivalAndReissueForTheEntireSquad(GameTestHelper helper) {
        var scene = new SquadScene(helper);
        var people = scene.people(2);
        var colony = scene.colony;
        scene.ownership.clearContext(scene.player);
        var move = SquadOrders.move(colony, people, scene.at(5, 9), false);
        var squad = move.squad();
        var ids = SquadOrders.members(colony, squad);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(move.status().routeComplete(), "the squad arrives"))
            .thenExecute(() -> {
                var status = move.status();
                helper.assertTrue(move.active() && status.phase() == UnitGroup.Phase.HOLDING
                    && status.waitingMembers() == 0 && status.failedMembers().isEmpty(), "all members are holding");
                move.cancel();
                helper.assertTrue(move.status().reason() == UnitGroup.EndReason.CANCELLED
                    && move.status().routeComplete(), "cancelling preserves completed progress");
                var unloaded = scene.unload(people.getLast());
                helper.assertTrue(ids.size() == 2 && SquadOrders.members(colony, squad).equals(ids)
                    && SquadOrders.idleRoster(colony, squad).isEmpty(), "never reissue with a partial roster");
                scene.reload(unloaded);
            })
            .thenWaitUntil(() -> helper.assertTrue(SquadOrders.idleRoster(colony, squad).isPresent(),
                "the entire squad is available again"))
            .thenExecute(() -> {
                var roster = SquadOrders.idleRoster(colony, squad).orElseThrow();
                var hold = SquadOrders.stop(colony, roster);
                helper.assertTrue(hold.squad().equals(squad) && !hold.id().equals(move.id()),
                    "reissue keeps membership with a new command ID");
                scene.groups.dissolve(scene.groups.group(squad).orElseThrow());
                helper.assertTrue(!hold.active() && SquadOrders.members(colony, squad).isEmpty()
                    && hold.status().reason() == UnitGroup.EndReason.CANCELLED, "disbanding ends the command");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aColonyWithoutPlayersCanEscortAndAttack(GameTestHelper helper) {
        var scene = new SquadScene(helper);
        var all = scene.people(3);
        var people = all.subList(0, 2);
        var anchor = all.getLast().mob();
        var colony = scene.colony;
        scene.ownership.clearContext(scene.player);
        scene.online(false);
        Charters.keep(colony, Charter.founded("outpost", Optional.empty()));
        var enemy = EntityType.WOLF.create(scene.level);
        enemy.setNoAi(true);
        enemy.moveTo(scene.player.position());
        scene.level.addFreshEntity(enemy);
        scene.bodies.add(enemy);
        refused(helper, () -> SquadOrders.follow(colony, people, enemy));
        refused(helper, () -> SquadOrders.follow(colony, people, people.getFirst().mob()));
        var escort = SquadOrders.follow(colony, people, anchor);
        refused(helper, () -> SquadOrders.attack(colony, people, anchor));
        helper.startSequence()
            .thenIdle(15)
            .thenExecute(() -> {
                helper.assertTrue(escort.active() && scene.groups.group(escort.squad()).orElseThrow().following()
                    .filter(anchor.getUUID()::equals).isPresent(), "the escort needs no player");
                var attack = SquadOrders.attack(colony, people, enemy);
                escort.cancel();
                helper.assertTrue(attack.active(), "the attack replaces the escort");
            })
            .thenIdle(3)
            .thenExecute(() -> {
                for (Body body : people) {
                    var order = scene.commands.current(body.id()).orElseThrow();
                    helper.assertTrue(order.mode() == ResidentCommands.Mode.ATTACK
                        && order.targetId().filter(enemy.getUUID()::equals).isPresent(),
                        "attack remains authorized without a player");
                }
                enemy.setTame(true, true);
            })
            .thenWaitUntil(() -> helper.assertTrue(people.stream().noneMatch(body -> scene.commands.current(body.id())
                .filter(order -> order.mode() == ResidentCommands.Mode.ATTACK).isPresent()), "a newly tamed target ends the attack"))
            .thenExecute(() -> {
                refused(helper, () -> SquadOrders.attack(colony, people, enemy));
                var hold = SquadOrders.stop(colony, people);
                hold.cancel();
                hold.cancel();
                helper.assertTrue(!hold.active() && people.stream().allMatch(body ->
                    scene.commands.current(body.id()).isEmpty()), "cancel lets the members go back to work");
            })
            .thenSucceed();
    }

    private static void refused(GameTestHelper helper, Runnable action) {
        try {
            action.run();
            helper.fail("order should have been refused");
        } catch (IllegalArgumentException expected) {
            // Refused before replacing the old order.
        }
    }
}
