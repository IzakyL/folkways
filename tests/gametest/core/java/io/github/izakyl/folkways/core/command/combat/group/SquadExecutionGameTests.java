package io.github.izakyl.folkways.core.command.combat.group;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysItems;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfile;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfiles;
import io.github.izakyl.folkways.vanilla.combat.weapon.PatrolSupplies;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class SquadExecutionGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SquadExecutionGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void wholeSquadKeepsItsIdentityAcrossCommandKinds(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(2);
        UnitGroup squad = f.groups.form(people);
        UUID id = squad.id();
        helper.assertTrue(squad.commandId().isEmpty() && squad.phase() == UnitGroup.Phase.IDLE
            && people.stream().allMatch(body -> f.commands.current(body.id()).isEmpty()),
            "forming a squad issues no orders");

        UnitGroup moving = f.groups.commandSelection(people.reversed(), List.of(f.line(12)), false);
        helper.assertValueEqual(moving.id(), id, "a move preserves the squad even with reversed selection order");
        var move = moving.commandId().orElseThrow();
        helper.assertTrue(f.groups.form(people) == moving && moving.commandId().orElseThrow().equals(move),
            "forming an existing squad leaves the active command alone");
        f.groups.commandSelectionPoints(people, List.of(f.at(16, 10)), -1, true);
        helper.assertTrue(squad.attackMove() && !squad.commandId().orElseThrow().equals(move),
            "attack move replaces the move on the same squad");

        BlockPos chest = f.lootChest();
        helper.assertValueEqual(f.groups.lootSelection(people, chest, chest).id(), id, "loot keeps the squad");
        helper.assertValueEqual(f.groups.attackSelection(people, f.enemy(15, 10), f.player).id(), id,
            "attack keeps the squad");
        helper.assertValueEqual(f.groups.stopSelection(people).id(), id, "stop keeps the squad");
        helper.assertTrue(people.stream().allMatch(body -> f.groups.ofResident(body.id()).orElseThrow() == squad),
            "every resident still belongs to the original squad");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void subsetLootSplitsTheSquadAndDissolveFreesOnlyTheSplitMembers(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(3);
        UnitGroup original = f.groups.form(people);
        BlockPos chest = f.lootChest();
        List<Body> subset = people.subList(0, 2);
        UnitGroup split = f.groups.lootSelection(subset, chest, chest);
        helper.assertTrue(!split.id().equals(original.id())
            && split.members().equals(Set.of(people.getFirst().id(), people.get(1).id()))
            && original.members().equals(Set.of(people.getLast().id())),
            "only the residents given the loot order transfer to a new squad");
        f.groups.dissolve(split);
        helper.assertTrue(f.groups.group(split.id()).isEmpty()
            && subset.stream().allMatch(body -> f.groups.ofResident(body.id()).isEmpty()
                && f.commands.current(body.id()).isEmpty())
            && f.groups.ofResident(people.getLast().id()).orElseThrow() == original,
            "dissolving the new squad frees its residents and leaves the old squad intact");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 500)
    public static void explicitAttackKeepsTheActualSquadAndHoldsInPlaceAfterTargetDeath(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(2);
        people.getLast().mob().moveTo(Vec3.atBottomCenterOf(f.at(18, 9).block(f.level)));
        f.groups.commandSelectionPoints(people, List.of(f.at(18, 10)), -1, false);
        UnitGroup original = f.groups.ofResident(people.getFirst().id()).orElseThrow();
        UUID previous = original.commandId().orElseThrow();
        Zombie enemy = f.enemy(10, 10);
        UnitGroup attacking = f.groups.attackSelection(people, enemy, f.player);
        f.ownership.trackGroup(f.player, attacking);
        helper.assertTrue(
            attacking == original && !attacking.commandId().orElseThrow().equals(previous),
            "a complete squad preserves its actual identity while replacing its command generation");
        helper.assertTrue(attacking.pointRoute().isEmpty(), "a new attack discards the old route permanently");
        enemy.kill();
        helper.startSequence()
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    attacking.phase() == UnitGroup.Phase.HOLDING,
                    "survivors hold their own positions after the target dies"))
            .thenExecute(
            () -> {
                helper.assertValueEqual(attacking.destinations(),
                    Map.of(people.getFirst().id(), f.at(2, 7), people.getLast().id(), f.at(18, 9)),
                    "neither survivor is recalled to a shared position");
                helper.assertValueEqual(
                    attacking.endReason(),
                    UnitGroup.EndReason.TARGET_DEFEATED,
                    "the completed attack exposes its target-death result");
                helper.assertTrue(
                    attacking.pointRoute().isEmpty()
                    && attacking.members().size() == 2
                    && people.stream().allMatch(body -> f.ownership.owns(f.player, body)),
                    "old travel never resumes and both survivors remain controlled");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 500)
    public static void attackTargetLossCannotCancelAnIndividualReplacement(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(2);
        Zombie enemy = f.enemy(14, 10);
        UnitGroup group = f.groups.attackSelection(people, enemy, f.player);
        ResidentCommands.Order replacement = f.commands.hold(people.getFirst(), f.at(5, 7));
        f.groups.tick(f.level.getServer());
        enemy.discard();
        helper.startSequence()
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    group.phase() == UnitGroup.Phase.HOLDING,
                    "the remaining member holds position after the target becomes unavailable"))
            .thenExecute(
            () -> {
                helper.assertValueEqual(
                    group.endReason(), UnitGroup.EndReason.TARGET_LOST, "loss remains observable");
                helper.assertTrue(
                    group.members().equals(Set.of(people.getLast().id())),
                    "a resident with a newer individual order leaves the old squad");
                group.release();
                helper.assertTrue(
                    f.commands.current(people.getFirst().id()).orElseThrow() == replacement,
                    "attack completion and old-group release preserve the new individual handle");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void targetRemovalKeepsHealthyDiscardsUnloadAndWorldChangesDistinctFromKilled(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(1);
        for (Entity.RemovalReason reason :
            List.of(
            Entity.RemovalReason.DISCARDED,
            Entity.RemovalReason.UNLOADED_TO_CHUNK,
            Entity.RemovalReason.CHANGED_DIMENSION,
            Entity.RemovalReason.KILLED)) {
            Zombie target = f.enemy(14, 10);
            helper.assertTrue(target.getHealth() > 0, "each removal begins with a healthy loaded target");
            UnitGroup group = f.groups.attackSelection(people, target, f.player);
            f.ownership.trackGroup(f.player, group);
            UUID generation = group.commandId().orElseThrow();
            ResidentCommands.Order attack = f.commands.current(people.getFirst().id()).orElseThrow();
            target.remove(reason);
            ResidentCommands.AttackEnd expected =
                reason == Entity.RemovalReason.KILLED
                ? ResidentCommands.AttackEnd.TARGET_DEFEATED
                : ResidentCommands.AttackEnd.TARGET_LOST;
            helper.assertValueEqual(
                attack.attackEnd(),
                expected,
                "the target's actual removal reason determines its terminal attack classification");
            f.groups.tick(f.level.getServer());
            helper.assertTrue(
                f.groups.ofResident(people.getFirst().id()).orElseThrow() == group
                && group.commandId().filter(generation::equals).isPresent()
                && group.destinations().equals(Map.of(people.getFirst().id(), f.at(2, 7)))
                && f.ownership.owns(f.player, people.getFirst()),
                "both loss and explicit KILLED retain actual squad identity, command generation and control"
                + " while holding in place");
            helper.assertValueEqual(
                group.endReason(),
                reason == Entity.RemovalReason.KILLED
                ? UnitGroup.EndReason.TARGET_DEFEATED
                : UnitGroup.EndReason.TARGET_LOST,
                "squad aggregation preserves the same removal classification");
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void runnerRefusalAfterTargetEscapesPreservesTheSpecificAttackEnd(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        // The leash uses three-dimensional distance. Escape vertically within the chunk that GameTest
        // already keeps entity ticking, so this callback test needs no cold neighboring chunks to load.
        BlockPos escaped = f.at(14, 10).block(f.level).above(65);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(f.level.isPositionEntityTicking(escaped),
                "the escaped target's chunk must keep its entity sections loaded"))
            .thenExecute(() -> assertEscapedTargetRefusal(helper, f, escaped));
    }

    private static void assertEscapedTargetRefusal(GameTestHelper helper, Fixture f, BlockPos escaped) {
        List<Body> people = f.people(2);
        Zombie enemy = f.enemy(14, 10);
        UnitGroup group = f.groups.attackSelection(people, enemy, f.player);
        var attacks = people.stream().map(body -> f.commands.current(body.id()).orElseThrow()).toList();
        // Keep the target loaded and inside the player bound, but beyond its attack-origin leash.
        // Deliver the real runner completion callback before the periodic command scan can release
        // the handles. Both orders now have Status.FAILED together with AttackEnd.OUT_OF_RANGE.
        enemy.moveTo(escaped.getX() + .5, escaped.getY(), escaped.getZ() + .5);
        try {
            var ended = ResidentCommands.class.getDeclaredMethod("ended", ResidentCommands.Order.class, Ending.class);
            ended.setAccessible(true);
            for (var order : attacks) {
                ended.invoke(
                    f.commands, order, new Ending.Failed(UUID.randomUUID(), () -> "folkways.test.target_escaped"));
            }
        } catch (ReflectiveOperationException unavailable) {
            throw new IllegalStateException(unavailable);
        }
        helper.assertTrue(
            attacks.stream()
            .allMatch(
            order ->
                order.status() == ResidentCommands.Status.FAILED
                    && order.attackEnd() == ResidentCommands.AttackEnd.OUT_OF_RANGE),
            "the fixture exercises failed runner status with a specific normal termination reason: "
                + attacks.stream().map(order -> order.status() + "/" + order.attackEnd()).toList());
        f.groups.tick(f.level.getServer());
        helper.assertTrue(
            group.endReason() == UnitGroup.EndReason.OUT_OF_RANGE && group.failedMembers().isEmpty(),
            "squad aggregation preserves the leash result instead of reporting a false complete or partial"
            + " execution failure");
        helper.assertTrue(
            group.members().size() == 2
            && group.destinations().equals(Map.of(people.getFirst().id(), f.at(2, 7), people.getLast().id(), f.at(2, 9))),
            "both terminal members retain their squad identity and hold their own positions");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void partialCrossGroupAttackTransfersOnlyTheExplicitSelection(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(4);
        UnitGroup first = f.groups.stopSelection(people.subList(0, 2));
        UnitGroup second = f.groups.stopSelection(people.subList(2, 4));
        first.hold(f.line(8));
        second.hold(f.line(10));
        var untouched =
            List.of(
            f.commands.current(people.get(1).id()).orElseThrow(),
            f.commands.current(people.get(3).id()).orElseThrow());
        UnitGroup attack = f.groups.attackSelection(List.of(people.get(0), people.get(2)), f.enemy(16, 10), f.player);
        helper.assertTrue(
            attack != first
            && attack != second
            && attack.members().size() == 2
            && first.members().equals(Set.of(people.get(1).id()))
            && second.members().equals(Set.of(people.get(3).id())),
            "a cross-group subset becomes one new squad and leaves unselected members in place");
        helper.assertTrue(
            untouched.stream().allMatch(order -> f.commands.current(order.resident()).orElseThrow() == order),
            "the transfer leaves unselected handles unchanged");
        var attacks = List.copyOf(attack.destinations().keySet());
        first.release();
        second.release();
        helper.assertTrue(
            attacks.stream()
            .allMatch(id -> f.commands.current(id).orElseThrow().mode() == ResidentCommands.Mode.ATTACK),
            "old groups cannot release the transferred attack handles");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void appendedPointsInheritTheirOriginalMovementPolicy(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(2);
        f.groups.appendSelectionPoint(people, f.at(12, 10), true);
        UnitGroup group = f.groups.ofResident(people.getFirst().id()).orElseThrow();
        UUID generation = group.commandId().orElseThrow();
        var handles = people.stream().map(body -> f.commands.current(body.id()).orElseThrow()).toList();
        try {
            f.groups.appendSelectionPoint(people, f.at(18, 10), false);
            helper.fail("changing the movement policy of an existing queue must be rejected");
        } catch (IllegalArgumentException expected) {
            helper.assertTrue(
                group.attackMove()
                && group.pointRoute().equals(List.of(f.at(12, 10)))
                && handles.stream()
                .allMatch(order -> f.commands.current(order.resident()).orElseThrow() == order),
                "a rejected mode change preserves route intent and every command handle");
        }
        f.groups.appendSelectionPoint(people, f.at(18, 10), true);
        helper.assertTrue(
            group.commandId().orElseThrow().equals(generation) && group.attackMove(),
            "a compatible append retains command identity and the attack-move policy");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1900)
    public static void oneUnreachableAttackMemberCannotKeepTheEntireSquadAttackingForever(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(2);
        // Only the first body is sealed in a dry standing cell. The other body can reach the
        // target.
        for (int y = 1; y <= 3; y++) {
            for (int x = 1; x <= 3; x++) {
                for (int z = 6; z <= 8; z++) {
                    if (x != 2 || z != 7) {
                        helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
                    }
                }
            }
        }
        UnitGroup group = f.groups.attackSelection(people, f.enemy(12, 10), f.player);
        f.ownership.trackGroup(f.player, group);
        helper.startSequence()
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    group.phase() == UnitGroup.Phase.HOLDING
                    || group.phase() == UnitGroup.Phase.IDLE,
                    "one unreachable member cannot keep any survivor attacking indefinitely"))
            .thenExecute(
            () -> {
                helper.assertTrue(
                    !group.failedMembers().isEmpty()
                    || group.endReason() == UnitGroup.EndReason.TIMED_OUT,
                    "the failed member or bounded failure remains observable");
                helper.assertTrue(
                    people.stream().allMatch(body -> f.ownership.owns(f.player, body)),
                    "bounded failure preserves squad control until the next command or explicit"
                    + " release");
                helper.assertTrue(
                    people.stream()
                    .noneMatch(
                    body ->
                        f.commands
                            .current(body.id())
                            .filter(
                            order ->
                                order.mode()
                                    == ResidentCommands.Mode
                                    .ATTACK)
                            .isPresent()),
                    "no old attack keeps pursuing");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void stopWithNoSafeLocalAnchorStillCancelsTheOldPursuit(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(2);
        UnitGroup group = f.groups.attackSelection(people, f.enemy(16, 10), f.player);
        f.ownership.trackGroup(f.player, group);
        var attacks = people.stream().map(body -> f.commands.current(body.id()).orElseThrow()).toList();
        for (int x = 0; x <= 5; x++) {
            for (int z = 4; z <= 12; z++) {
                for (int y = -3; y <= 0; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
        UnitGroup stopped = f.groups.stopSelection(people);
        f.ownership.trackGroup(f.player, stopped);
        helper.assertTrue(
            stopped == group
            && stopped.phase() == UnitGroup.Phase.IDLE
            && stopped.commandId().isEmpty()
            && stopped.endReason() == UnitGroup.EndReason.NO_SAFE_ANCHOR,
            "unsafe footing ends the stop command and leaves the squad idle");
        helper.assertTrue(
            attacks.stream().allMatch(order -> order.status() == ResidentCommands.Status.RELEASED)
            && people.stream()
            .allMatch(
            body ->
                f.commands.current(body.id()).isEmpty()
                    && f.ownership.owns(f.player, body)),
            "stop always cancels pursuing handles and retains selection ownership even without safe footing");
        helper.assertValueEqual(stopped.members(), Set.of(people.getFirst().id(), people.getLast().id()),
            "a failed stop retains both members");
        for (int x = 0; x <= 5; x++) {
            for (int z = 4; z <= 12; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        helper.assertTrue(f.groups.stopSelection(people) == group && group.commandId().isPresent(),
            "the same squad accepts a new stop on solid ground");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void attackMoveResumesTheInterruptedStopAfterCombat(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(1);
        f.groups.commandSelectionPoints(people, List.of(f.at(18, 10), f.at(18, 17)), 0, true);
        UnitGroup group = f.groups.ofResident(people.getFirst().id()).orElseThrow();
        Zombie enemy = f.enemy(7, 9);
        AtomicReference<WorldPos> captain = new AtomicReference<>();
        AtomicReference<Map<UUID, WorldPos>> slots = new AtomicReference<>();
        helper.startSequence()
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    enemy.getHealth() < enemy.getMaxHealth(),
                    "attack move automatically engages an unprovoked hostile through the actual"
                    + " weapon runner"))
            .thenExecute(
            () -> {
                captain.set(group.captain().orElseThrow());
                slots.set(group.destinations());
                helper.assertValueEqual(
                    group.patrolStop(), 0, "combat cannot skip the first mandatory stop");
                enemy.setHealth(200);
            })
            .thenIdle(10)
            .thenExecute(
            () -> {
                helper.assertTrue(
                    group.captain().orElseThrow().equals(captain.get())
                    && group.destinations().equals(slots.get()),
                    "combat preserves the current waypoint and assigned destination");
                enemy.kill();
            })
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    group.captain().orElseThrow().equals(f.at(18, 10))
                    && group.phase() == UnitGroup.Phase.HOLDING,
                    "the resident resumes and physically reaches the original mandatory stop"))
            .thenIdle(19)
            .thenExecute(
            () ->
                helper.assertValueEqual(
                    group.patrolStop(), 0, "the original stop still receives its dwell"))
            .thenWaitUntil(
            () ->
                helper.assertValueEqual(
                    group.patrolStop(), 1, "the next mandatory stop follows the dwell"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 500)
    public static void engagedMemberOnlyPausesItsOwnAttackMove(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(2);
        var first = people.getFirst();
        var second = people.getLast();
        f.groups.appendSelectionPoint(people, f.at(7, 8), true);
        f.groups.appendSelectionPoint(people, f.at(17, 8), true);
        var group = f.groups.ofResident(first.id()).orElseThrow();
        var fighting = f.commands.current(first.id()).orElseThrow();
        var initial = group.destinations();
        // Renew only the first guard's combat lease, independently of hostile detection range.
        fighting.engaging();
        helper.startSequence()
            .thenWaitUntil(() -> {
                fighting.engaging();
                var destination = group.destinations().get(second.id());
                helper.assertTrue(destination != null && destination.cell().closerThan(f.at(17, 8).cell(), 4),
                    "the other guard advances to the second waypoint while the first is engaged");
            })
            .thenExecute(() -> {
                helper.assertTrue(f.commands.current(first.id()).orElseThrow() == fighting
                    && group.destinations().get(first.id()).equals(initial.get(first.id())),
                    "progress by another guard preserves the engaged guard's original order");
            })
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete()
                && group.failedMembers().isEmpty()
                && people.stream().allMatch(body -> body.mob().blockPosition().closerThan(f.at(17, 8).cell(), 4)),
                "the first guard resumes and completes its route once its lease expires"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 500)
    public static void stopRetainsControlButReleaseRemovesSelectedMembersFromEveryShortcut(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        List<Body> people = f.people(2);
        people.getLast().mob().moveTo(Vec3.atBottomCenterOf(f.at(19, 9).block(f.level)));
        f.ownership.bindGroup(f.player, 0);
        f.ownership.bindGroup(f.player, 8);
        UnitGroup attacking = f.groups.attackSelection(people, f.enemy(16, 10), f.player);
        f.ownership.trackGroup(f.player, attacking);
        UnitGroup stopped = f.groups.stopSelection(people);
        f.ownership.trackGroup(f.player, stopped);
        helper.assertTrue(
            stopped == attacking
            && stopped.pointRoute().isEmpty()
            && people.stream().allMatch(body -> f.ownership.owns(f.player, body)),
            "stop keeps the same complete squad and its control lease");
        helper.startSequence()
            .thenWaitUntil(
            () ->
                helper.assertValueEqual(
                    stopped.phase(),
                    UnitGroup.Phase.HOLDING,
                    "stop retains control at each member's current position"))
            .thenExecute(
            () -> {
                helper.assertValueEqual(stopped.destinations(),
                    Map.of(people.getFirst().id(), f.at(2, 7), people.getLast().id(), f.at(19, 9)),
                    "stopping a dispersed squad does not pull its members together");
                helper.assertTrue(
                    f.ownership.releaseSelected(f.player, List.of(people.getFirst().id())),
                    "release accepts the selected subset");
                var state = f.ownership.snapshot(f.player);
                helper.assertTrue(
                    !state.selection().contains(people.getFirst().id())
                    && state.groups().stream()
                    .noneMatch(group -> group.contains(people.getFirst().id())),
                    "release clears every selected reference atomically");
                helper.assertTrue(
                    !f.ownership.owns(f.player, people.getFirst())
                    && f.ownership.owns(f.player, people.getLast())
                    && stopped.members().equals(Set.of(people.getFirst().id(), people.getLast().id())),
                    "releasing one input lease leaves both members in the squad");
                helper.assertTrue(
                    people.stream().allMatch(body -> f.commands.current(body.id()).isPresent()),
                    "the squad still owns both hold orders");
            })
            .thenSucceed();
    }

    private static final class Fixture {
        final GameTestHelper helper;
        final ServerLevel level;
        final Colony colony;
        final ResidentCommands commands;
        final UnitGroups groups;
        final CombatSelectionOwnership ownership;
        final ServerPlayer player;
        final LaborFixture labour;
        final List<Body> bodies = new ArrayList<>();
        final List<Zombie> enemies = new ArrayList<>();
        final Map<UUID, ServerPlayer> playerIndex;

        @SuppressWarnings("unchecked")
        Fixture(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            commands = ResidentCommands.of(colony);
            groups = UnitGroups.of(colony);
            ownership = CombatSelectionOwnership.of(colony);
            player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "squad_test"));
            player.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.of(colony.id()));
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(FolkwaysItems.COLONY_BOOK.get()));
            BlockPos feet = at(10, 10).block(level);
            player.moveTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
            Charters.keep(colony, Charter.founded("squad test", player.getUUID()));
            labour = new LaborFixture(colony, level);
            // Explicit attack authority deliberately uses the real server player index. Install
            // only
            // this fixture's random UUID there, then remove it on both passing and failing cleanup.
            try {
                var field = PlayerList.class.getDeclaredField("playersByUUID");
                field.setAccessible(true);
                playerIndex = (Map<UUID, ServerPlayer>) field.get(level.getServer().getPlayerList());
            } catch (ReflectiveOperationException unavailable) {
                throw new IllegalStateException(unavailable);
            }
            Cleanup.on(helper, this::close);
            playerIndex.put(player.getUUID(), player);
            for (int x = 0; x < 22; x++) {
                for (int z = 0; z < 22; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }
            helper.onEachTick(
                () -> {
                    ownership.heartbeat(player);
                    labour.tick();
                });
        }

        WorldPos at(int x, int z) {
            return WorldPos.of(level, helper.absolutePos(new BlockPos(x, 1, z)));
        }

        Deployment line(int x) {
            return new Deployment(at(x, 7), at(x, 13), new Vec3(1, 0, 0), new Deployment.Formation(2));
        }

        List<Body> people(int count) {
            List<Body> people = new ArrayList<>();
            for (int n = 0; n < count; n++) {
                Body body = PersonBody.RESIDENT.get().create(level);
                BlockPos cell = at(2, 7 + n * 2).block(level);
                body.mob().moveTo(cell.getX() + .5, cell.getY(), cell.getZ() + .5);
                level.addFreshEntity(body.mob());
                colony.hold(PersonContent.ID, Claimed.Entity.of(body.mob())).orElseThrow();
                body.joinColony(colony.id());
                arm(colony, body, "Melee", ItemSpec.of(Tags.Items.MELEE_WEAPON_TOOLS));
                body.pack().insert(new ItemStack(Items.IRON_SWORD));
                bodies.add(body);
                people.add(body);
            }
            ownership.select(player, people.stream().map(Body::id).toList());
            return List.copyOf(people);
        }

        BlockPos lootChest() {
            BlockPos chest = at(12, 7).block(level);
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            Containers.at(level, chest).orElseThrow().setItem(0, new ItemStack(Items.DIAMOND));
            return chest;
        }

        Zombie enemy(int x, int z) {
            Zombie enemy = EntityType.ZOMBIE.create(level);
            enemy.setNoAi(true);
            enemy.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
            BlockPos at = at(x, z).block(level);
            enemy.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
            level.addFreshEntity(enemy);
            enemies.add(enemy);
            return enemy;
        }

        void close() {
            try {
                ownership.clearContext(player);
                labour.close();
                bodies.forEach(body -> body.mob().discard());
                enemies.forEach(Zombie::discard);
                colony.raze();
            } finally {
                playerIndex.remove(player.getUUID(), player);
                player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            }
        }
    }

    private static void arm(Colony colony, Body body, String name, ItemSpec weapon) {
        LoadoutProfiles profiles = LoadoutProfiles.of(colony);
        LoadoutProfile profile =
            profiles.all().stream()
            .filter(one -> one.name().equals(name))
            .findFirst()
            .orElseGet(() -> profiles.add(profiles.create(name).id(), LoadoutProfile.Entry.weapon(weapon)));
        profiles.assign(List.of(body.id()), Optional.of(profile.id()));
    }

    private static void assignLoadout(
        PatrolSupplies supplies,
        Body body, String name) {
        var profiles = supplies.profiles();
        var profile = profiles.all().stream().filter(value -> value.name().equals(name)).findFirst()
            .orElseGet(() -> {
                var created = profiles.create(name);
                var weapon = switch (name) {
                    case "melee" -> ItemSpec.of(
                        Tags.Items.MELEE_WEAPON_TOOLS);
                    case "bow" -> ItemSpec.of(Items.BOW);
                    case "crossbow" -> ItemSpec.of(Items.CROSSBOW);
                    default -> throw new IllegalArgumentException(name);
                };
                var entries = new ArrayList<LoadoutProfile.Entry>();
                entries.add(LoadoutProfile.Entry.weapon(weapon));
                if (!name.equals("melee")) {
                    entries.add(LoadoutProfile.Entry.supply(
                        ItemSpec.of(ItemTags.ARROWS), 8, 8));
                }
                profiles.replace(new LoadoutProfile(
                    created.id(), created.name(), entries));
                return profiles.get(created.id()).orElseThrow();
            });
        profiles.assign(List.of(body.id()), Optional.of(profile.id()));
    }
}
