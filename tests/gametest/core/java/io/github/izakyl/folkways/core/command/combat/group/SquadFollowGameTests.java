package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.command.combat.net.SelectionOrders;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Follow, through the calls the overhead command packets make. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SquadFollowGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SquadFollowGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void followersKeepAroundThePlayerWhoOrderedThem(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(3);
        UnitGroup squad = scene.groups.form(people);
        helper.assertTrue(squad.following().isEmpty() && squad.commandId().isEmpty(), "forming a squad is no order");
        follow(helper, scene, people);
        helper.assertTrue(squad.following().filter(scene.player.getUUID()::equals).isPresent(),
            "without a named target the squad follows the player giving the order");
        helper.assertValueEqual(Set.copyOf(scene.ownership.snapshot(scene.player).groups().getLast()), ids(people),
            "followers are the player's own shortcut");
        var command = squad.commandId().orElseThrow();
        helper.startSequence()
            .thenWaitUntil(() -> around(helper, scene, people, scene.player))
            .thenExecute(() -> scene.stand(18, 18))
            .thenWaitUntil(() -> around(helper, scene, people, scene.player))
            .thenExecute(() -> scene.stand(4, 18))
            .thenWaitUntil(() -> around(helper, scene, people, scene.player))
            .thenExecute(() -> helper.assertTrue(squad.commandId().orElseThrow().equals(command)
                && squad.members().size() == 3, "one order covers the whole way"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void aStandingPlayerCausesNoNewOrders(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(2);
        follow(helper, scene, people);
        AtomicReference<List<UUID>> settled = new AtomicReference<>();
        helper.startSequence()
            .thenWaitUntil(() -> around(helper, scene, people, scene.player))
            .thenExecute(() -> settled.set(orders(scene, people)))
            .thenExecute(() -> scene.stand(11, 10))
            .thenIdle(60)
            .thenExecute(() -> helper.assertValueEqual(orders(scene, people), settled.get(),
                "a step of the player is no reason to plan again"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void followersHoldWhileThePlayerIsAwayAndResumeOnReturn(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(2);
        UnitGroup squad = scene.groups.form(people);
        follow(helper, scene, people);
        helper.startSequence()
            .thenWaitUntil(() -> around(helper, scene, people, scene.player))
            .thenExecute(() -> {
                scene.player.setServerLevel(scene.nether.level);
                scene.player.moveTo(scene.nether.at(8, 8));
            })
            .thenWaitUntil(() -> waiting(helper, scene, squad, people))
            .thenExecute(() -> scene.stand(18, 4))
            .thenWaitUntil(() -> around(helper, scene, people, scene.player))
            .thenExecute(() -> scene.online(false))
            .thenWaitUntil(() -> waiting(helper, scene, squad, people))
            .thenExecute(() -> {
                scene.stand(4, 4);
                scene.online(true);
            })
            .thenWaitUntil(() -> around(helper, scene, people, scene.player))
            .thenExecute(() -> scene.player.setHealth(0))
            .thenWaitUntil(() -> waiting(helper, scene, squad, people))
            .thenExecute(() -> {
                scene.stand(16, 12);
                scene.player.setHealth(scene.player.getMaxHealth());
            })
            .thenWaitUntil(() -> around(helper, scene, people, scene.player))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 800)
    public static void aFollowerSetDownBesideThePlayerInAnotherDimensionResumes(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(2);
        UnitGroup squad = scene.groups.form(people);
        follow(helper, scene, people);
        AtomicReference<Body> sent = new AtomicReference<>();
        helper.startSequence()
            .thenIdle(20)
            .thenExecute(() -> {
                scene.player.setServerLevel(scene.nether.level);
                scene.player.moveTo(scene.nether.at(12, 12));
                sent.set(scene.transfer(people.getFirst(), 3, 3));
            })
            .thenWaitUntil(() -> around(helper, scene, List.of(sent.get()), scene.player))
            .thenExecute(() -> helper.assertTrue(squad.members().size() == 2
                && mode(scene, people.getLast()).filter(ResidentCommands.Mode.HOLD::equals).isPresent(),
                "the other one waits in the old dimension"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void anyOtherOrderReplacesFollowing(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(2);
        UnitGroup squad = scene.groups.form(people);
        UUID colony = scene.colony.id();
        List<UUID> ids = List.copyOf(ids(people));
        follow(helper, scene, people);
        helper.assertTrue(SelectionOrders.submit(scene.player, colony, ids, List.of(scene.at(18, 10)), -1, false),
            "move is accepted");
        assertReplaced(helper, scene, squad, UnitGroup.CommandKind.DIRECT);
        follow(helper, scene, people);
        helper.assertTrue(SelectionOrders.stop(scene.player, colony, ids), "stop is accepted");
        assertReplaced(helper, scene, squad, UnitGroup.CommandKind.STOP);
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 700)
    public static void aFightingFollowerDefendsItselfAndThenCatchesUp(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(2);
        follow(helper, scene, people);
        Body fighter = people.getFirst();
        AtomicReference<ResidentCommands.Order> fight = new AtomicReference<>();
        helper.startSequence()
            .thenWaitUntil(() -> around(helper, scene, people, scene.player))
            .thenExecute(() -> {
                fight.set(scene.commands.current(fighter.id()).orElseThrow());
                fight.get().engaging();
                scene.stand(18, 18);
            })
            .thenExecuteFor(40, () -> {
                fight.get().engaging();
                helper.assertTrue(scene.commands.current(fighter.id()).orElseThrow() == fight.get(),
                    "a fight is not interrupted to keep up");
            })
            .thenWaitUntil(() -> around(helper, scene, people, scene.player))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void onlyAKeeperMayGiveTheOrder(GameTestHelper helper) {
        SquadScene scene = new SquadScene(helper);
        List<Body> people = scene.people(2);
        UnitGroup squad = scene.groups.form(people);
        List<UUID> ids = List.copyOf(ids(people));
        UUID colony = scene.colony.id();
        ServerPlayer stranger = scene.visitor("squad_stranger");
        stranger.moveTo(scene.player.position());
        helper.assertFalse(SelectionOrders.follow(stranger, colony, ids, Optional.empty())
            || SelectionOrders.follow(stranger, colony, ids, Optional.of(scene.player.getUUID())), "a stranger is refused");
        Entity zombie = EntityType.ZOMBIE.create(scene.level);
        zombie.moveTo(scene.player.position());
        scene.level.addFreshEntity(zombie);
        scene.bodies.add(zombie);
        for (UUID target : List.of(stranger.getUUID(), zombie.getUUID(), ids.getFirst(), UUID.randomUUID())) {
            helper.assertFalse(SelectionOrders.follow(scene.player, colony, ids, Optional.of(target)),
                "a keeper cannot have the squad follow a stranger, an enemy, itself or nobody");
        }
        zombie.discard();
        helper.assertTrue(squad.commandId().isEmpty(), "refused orders change nothing");
        follow(helper, scene, people);
        Charters.keep(scene.colony, Charter.founded("new keeper", UUID.randomUUID()));
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(squad.following().isEmpty()
                && squad.endReason() == UnitGroup.EndReason.AUTHORITY_LOST
                && people.stream().allMatch(body -> scene.commands.current(body.id()).isEmpty()),
                "following ends with the player's authority"))
            .thenSucceed();
    }

    private static void follow(GameTestHelper helper, SquadScene scene, List<Body> people) {
        helper.assertTrue(SelectionOrders.follow(scene.player, scene.colony.id(), List.copyOf(ids(people)),
            Optional.empty()), "follow is accepted");
    }

    private static void assertReplaced(GameTestHelper helper, SquadScene scene, UnitGroup squad,
            UnitGroup.CommandKind kind) {
        helper.assertTrue(squad.commandKind() == kind && squad.following().isEmpty()
            && scene.ownership.snapshot(scene.player).groups().getLast().isEmpty(), kind + " replaces following");
    }

    private static void around(GameTestHelper helper, SquadScene scene, List<Body> people, Entity anchor) {
        for (Body body : people) {
            helper.assertTrue(body.mob().level() == anchor.level() && body.mob().distanceTo(anchor) < 7
                && mode(scene, body).filter(ResidentCommands.Mode.GUARD::equals).isPresent()
                && scene.commands.current(body.id()).orElseThrow().status() == ResidentCommands.Status.HOLDING,
                "each follower has a place around the player; at " + body.mob().position() + " player "
                    + anchor.position() + " order " + mode(scene, body));
            for (Body other : people) {
                helper.assertTrue(other == body || other.mob().distanceTo(body.mob()) > 1, "followers keep apart");
            }
        }
    }

    private static void waiting(GameTestHelper helper, SquadScene scene, UnitGroup squad, List<Body> people) {
        helper.assertTrue(squad.phase() == UnitGroup.Phase.WAITING && squad.following().isPresent()
            && people.stream().allMatch(body ->
                mode(scene, body).filter(ResidentCommands.Mode.HOLD::equals).isPresent()),
            "followers hold in place and keep their order; phase=" + squad.phase());
    }

    private static Optional<ResidentCommands.Mode> mode(SquadScene scene, Body body) {
        return scene.commands.current(body.id()).map(ResidentCommands.Order::mode);
    }

    private static List<UUID> orders(SquadScene scene, List<Body> people) {
        return people.stream().map(body -> scene.commands.current(body.id()).orElseThrow().id()).toList();
    }

    private static Set<UUID> ids(List<Body> people) {
        return people.stream().map(Body::id).collect(java.util.stream.Collectors.toSet());
    }
}
