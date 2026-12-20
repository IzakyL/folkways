package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfile;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfiles;
import io.github.izakyl.folkways.vanilla.combat.weapon.PatrolSupplies;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class PointQueueGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(PointQueueGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 3000)
    public static void clicksAppendDuringTravelWithoutRewindingAndCloseOnlyTheChosenSuffix(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        List<WorldPos> route = List.of(scene.at(12, 8), scene.at(18, 8), scene.at(18, 16), scene.at(8, 16));
        scene.groups.appendSelectionPoint(scene.people, route.getFirst(), false);
        UnitGroup group = scene.group();
        helper.assertTrue(
            group.pointQueueOpen()
            && group.pointRoute().equals(List.of(route.getFirst()))
            && !scene.handles().isEmpty(),
            "the first click owns actual movement immediately");
        // Observe each member separately. Two members may be on different legs of the same loop.
        int[] stops = {0, 1, 2, 3, 1, 2};
        int[] visits = new int[scene.people.size()];
        helper.onEachTick(() -> {
            for (int i = 0; i < visits.length; i++) {
                if (visits[i] == stops.length) continue;
                Body body = scene.people.get(i);
                if (scene.holdingNear(body, route.get(stops[visits[i]]))) visits[i]++;
            }
        });
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(
                scene.people.getFirst().mob().blockPosition().distSqr(scene.at(2, 7).cell()) >= 4
                    && group.patrolStop() == 0,
                "the initial click starts movement before any second click is sent"))
            .thenExecute(
            () -> {
                WorldPos movingCaptain = group.captain().orElseThrow();
                List<ResidentCommands.Order> handles = scene.handles();
                for (WorldPos point : route.subList(1, route.size())) {
                    scene.groups.appendSelectionPoint(scene.people.reversed(), point, false);
                    scene.assertUnchanged(group, handles, movingCaptain, 0);
                }
                scene.groups.appendSelectionPoint(scene.people, route.get(1), false);
                scene.assertUnchanged(group, handles, movingCaptain, 0);
                helper.assertTrue(
                    group.pointRoute().equals(route)
                    && group.cycleStart() == 1
                    && !group.pointQueueOpen(),
                    "A-B-C-D-B closes B-C-D while keeping A as an unvisited mandatory prefix");
            })
            .thenWaitUntil(() -> helper.assertTrue(
                java.util.Arrays.stream(visits).allMatch(count -> count == stops.length),
                "each member visits the prefix once and repeats the chosen suffix in order"))
            .thenExecute(
            () -> {
                helper.assertTrue(
                    group.pointRoute().equals(route) && group.cycleStart() == 1,
                    "prefix and cycle remain distinct transient route intent");
                group.release();
                helper.assertTrue(
                    group.captain().isEmpty() && group.pointRoute().isEmpty() && scene.handles().isEmpty(),
                    "release forgets the captain, cycle and every owned runner handle");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 3800)
    public static void aLateAppendWakesTheLastStopWithoutRepeatingItsDwellOrTimingOut(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        WorldPos first = scene.at(8, 10);
        WorldPos second = scene.at(16, 10);
        scene.groups.appendSelectionPoint(scene.people, first, false);
        UnitGroup group = scene.group();
        var generation = group.pointCommandId();
        AtomicLong lastArrival = new AtomicLong(Long.MIN_VALUE);
        AtomicBoolean completed = new AtomicBoolean();
        helper.onEachTick(
            () -> {
                if (group.patrolStop() != 0 || completed.get()) {
                    return;
                }
                if (scene.holding()) {
                    lastArrival.compareAndSet(Long.MIN_VALUE, scene.level.getGameTime());
                } else {
                    lastArrival.set(Long.MIN_VALUE);
                }
                if (group.routeComplete()) {
                    completed.set(true);
                    helper.assertTrue(
                        lastArrival.get() != Long.MIN_VALUE && scene.level.getGameTime() - lastArrival.get() >= 20,
                        "an open terminal point completes only after the last member finishes its own twenty-tick dwell");
                }
            });
        helper.startSequence()
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    group.phase() == UnitGroup.Phase.HOLDING, "members hold the first point"))
            // A completed open endpoint is waiting for input, not a stalled 2400-tick route
            // leg.
            .thenIdle(2450)
            .thenExecute(
            () -> {
                helper.assertTrue(
                    group.pointQueueOpen() && group.patrolStop() == 0 && group.routeComplete(),
                    "the open endpoint finishes its dwell and retains its complete squad and queue while waiting");
                scene.assertAtDestinations(group);
                List<ResidentCommands.Order> handles = scene.handles();
                scene.groups.appendSelectionPoint(scene.people, second, false);
                scene.assertUnchanged(group, handles, first, 0);
                helper.assertFalse(
                    group.routeComplete(), "an accepted next point clears terminal completion immediately");
                helper.assertTrue(
                    group.pointRoute().equals(List.of(first, second)) && group.pointCommandId().equals(generation),
                    "appending keeps the authored history and the original command generation");
            })
            .thenIdle(2)
            .thenExecute(
            () ->
                helper.assertValueEqual(
                    group.patrolStop(),
                    1,
                    "a late append advances immediately using the already completed dwell"))
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    group.patrolStop() == 1 && group.routeComplete(),
                    "all members reach the appended point and complete its dwell without restarting the prefix"))
            .thenExecute(
            () -> {
                helper.assertTrue(
                    group.captain().orElseThrow().equals(second), "the late point is the new anchor");
                scene.assertAtDestinations(group);
                group.release();
                helper.assertTrue(
                    !group.pointQueueOpen()
                    && group.pointRoute().isEmpty()
                    && scene.handles().isEmpty(),
                    "release forgets the waiting queue and all of its owned handles");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 3800)
    public static void longCombatPausesOnlyTheEngagedMembersRoute(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        List<WorldPos> stops = List.of(scene.at(8, 10), scene.at(16, 10));
        for (var stop : stops) scene.groups.appendSelectionPoint(scene.people, stop, true);
        UnitGroup group = scene.group();
        var generation = group.pointCommandId();
        Body fighter = scene.people.getFirst();
        List<Body> others = scene.people.subList(1, scene.people.size());
        AtomicBoolean fighting = new AtomicBoolean();
        AtomicLong returnedAt = new AtomicLong(Long.MIN_VALUE);
        // Renew one real guard lease beyond the travel timeout. Other members should finish both legs.
        helper.onEachTick(() -> {
            var order = scene.commands.current(fighter.id()).orElseThrow();
            if (fighting.get()) {
                order.engaging();
            } else if (!order.engaged() && scene.holdingNear(fighter, stops.getFirst())) {
                returnedAt.compareAndSet(Long.MIN_VALUE, scene.level.getGameTime());
            }
        });
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(scene.holdingNear(fighter, stops.getFirst()),
                "the guard reaches the first stop"))
            .thenExecute(() -> {
                fighting.set(true);
                scene.commands.current(fighter.id()).orElseThrow().engaging();
            })
            .thenIdle(2450)
            .thenExecute(() -> {
                helper.assertTrue(others.stream().allMatch(body -> scene.holdingNear(body, stops.getLast())),
                    "the other members finish the route during the fight");
                helper.assertTrue(group.failedMembers().isEmpty() && !group.routeComplete()
                    && group.pointCommandId().equals(generation) && group.patrolStop() == 0,
                    "the fighting member retains the first stop without a travel timeout");
                fighting.set(false);
                returnedAt.set(Long.MIN_VALUE);
            })
            .thenWaitUntil(() -> helper.assertTrue(group.patrolStop() == 1,
                "the guard resumes its own route after combat"))
            .thenExecute(() -> helper.assertTrue(returnedAt.get() != Long.MIN_VALUE
                && scene.level.getGameTime() - returnedAt.get() >= 20,
                "the guard completes its own twenty combat-free ticks before leaving"))
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(),
                "the last guard completes the second stop"))
            .thenExecute(() -> {
                scene.assertAtDestinations(group);
                helper.assertTrue(group.pointRoute().equals(stops) && group.pointCommandId().equals(generation),
                    "combat preserves the authored points and command identity");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void invalidAppendsPreserveTheLiveQueueAndSixteenPointsCanStillClose(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.groups.appendSelectionPoint(scene.people, scene.at(5, 14), false);
        UnitGroup group = scene.group();
        List<ResidentCommands.Order> handles = scene.handles();
        WorldPos captain = group.captain().orElseThrow();
        helper.setBlock(new BlockPos(18, 1, 18), Blocks.STONE);
        for (WorldPos invalid : List.of(scene.at(18, 18), scene.at(150, 10))) {
            scene.assertRejected(() -> scene.groups.appendSelectionPoint(scene.people, invalid, false));
            scene.assertUnchanged(group, handles, captain, 0);
            helper.assertTrue(
                group.pointRoute().equals(List.of(scene.at(5, 14))) && group.pointQueueOpen(),
                "unsafe and distant appends preserve the accepted open queue before capacity is reached");
        }
        for (int x = 6; x <= 20; x++) {
            scene.groups.appendSelectionPoint(scene.people, scene.at(x, 14), false);
        }
        List<WorldPos> points = group.pointRoute();
        helper.assertValueEqual(points.size(), 16, "sixteen distinct accepted clicks remain bounded");
        for (WorldPos invalid : List.of(scene.at(20, 14), scene.at(20, 17))) {
            scene.assertRejected(() -> scene.groups.appendSelectionPoint(scene.people, invalid, false));
            scene.assertUnchanged(group, handles, captain, 0);
            helper.assertTrue(
                group.pointRoute().equals(points) && group.cycleStart() == -1 && group.pointQueueOpen(),
                "duplicate-tail and over-capacity clicks cannot alter accepted intent");
        }
        scene.groups.appendSelectionPoint(scene.people, points.get(1), false);
        helper.assertTrue(
            group.cycleStart() == 1 && !group.pointQueueOpen() && group.pointRoute().equals(points),
            "closing an existing point does not consume a seventeenth slot");
        scene.assertRejected(() -> scene.groups.appendSelectionPoint(scene.people, scene.at(10, 18), false));
        scene.assertUnchanged(group, handles, captain, 0);
        helper.assertValueEqual(group.cycleStart(), 1, "a closed route rejects further intent without reopening");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void anInvalidFirstClickPreservesThePreviousCommandAndNormalMoveReplacesTheWholeQueue(
        GameTestHelper helper) {
        Scene scene = new Scene(helper);
        WorldPos first = scene.at(10, 10);
        scene.groups.commandSelectionPoints(scene.people, List.of(first), -1, false);
        UnitGroup original = scene.group();
        List<ResidentCommands.Order> handles = scene.handles();
        WorldPos captain = original.captain().orElseThrow();
        helper.setBlock(new BlockPos(18, 1, 18), Blocks.STONE);
        scene.assertRejected(() -> scene.groups.appendSelectionPoint(scene.people, scene.at(18, 18), false));
        scene.assertUnchanged(original, handles, captain, 0);
        helper.assertTrue(
            !original.pointQueueOpen() && original.pointRoute().equals(List.of(first)),
            "an invalid first append cannot convert or release a normal move");
        scene.groups.appendSelectionPoint(scene.people, scene.at(16, 10), false);
        scene.assertUnchanged(original, handles, captain, 0);
        helper.assertTrue(
            original.pointQueueOpen() && original.pointRoute().size() == 2,
            "a valid normal target can become the prefix of the first appended queue");
        WorldPos replacement = scene.at(8, 16);
        scene.groups.commandSelectionPoints(scene.people, List.of(replacement), -1, false);
        UnitGroup next = scene.group();
        helper.assertTrue(
            next == original
            && next.pointRoute().equals(List.of(replacement))
            && next.cycleStart() == -1
            && !next.pointQueueOpen(),
            "ordinary right click replaces the complete queue with its new target");
        helper.assertTrue(
            handles.stream().allMatch(order -> order.status() == ResidentCommands.Status.RELEASED),
            "replacement relinquishes the old handles only after its new batch is accepted");
        helper.succeed();
    }

    private static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final Colony colony;
        final UnitGroups groups;
        final ResidentCommands commands;
        final LaborFixture simulation;
        final List<Body> people = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            groups = UnitGroups.of(colony);
            commands = ResidentCommands.of(colony);
            simulation = new LaborFixture(colony, level);
            for (int x = 0; x < 22; x++) {
                for (int z = 0; z < 22; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }
            for (int n = 0; n < 4; n++) {
                Body body = PersonBody.RESIDENT.get().create(level);
                BlockPos cell = at(2, 7 + n * 2).block(level);
                body.mob().moveTo(cell.getX() + .5, cell.getY(), cell.getZ() + .5);
                level.addFreshEntity(body.mob());
                colony.hold(PersonContent.ID, Claimed.Entity.of(body.mob())).orElseThrow();
                body.joinColony(colony.id());
                arm(colony, body, "Melee", ItemSpec.of(Tags.Items.MELEE_WEAPON_TOOLS));
                people.add(body);
            }
            helper.onEachTick(simulation::tick);
            Cleanup.on(helper, this::close);
        }

        WorldPos at(int x, int z) {
            return WorldPos.of(level, helper.absolutePos(new BlockPos(x, 1, z)));
        }

        UnitGroup group() {
            return groups.ofResident(people.getFirst().id()).orElseThrow();
        }

        List<ResidentCommands.Order> handles() {
            return people.stream().flatMap(body -> commands.current(body.id()).stream()).toList();
        }

        void assertUnchanged(UnitGroup group, List<ResidentCommands.Order> handles, WorldPos captain, int stop) {
            helper.assertTrue(
                people.stream().allMatch(body -> groups.ofResident(body.id()).orElseThrow() == group)
                && handles().equals(handles)
                && group.captain().orElseThrow().equals(captain)
                && group.patrolStop() == stop,
                "route edits retain actual membership, owned handles, captain and progress");
        }

        void assertRejected(Runnable attempt) {
            try {
                attempt.run();
                helper.fail("invalid append must be rejected");
            } catch (IllegalArgumentException expected) {
            }
        }

        boolean holdingNear(Body body, WorldPos point) {
            return commands.current(body.id())
                .filter(order -> order.status() == ResidentCommands.Status.HOLDING
                    && order.destination().cell().distSqr(point.cell()) <= 9
                    && Reach.standingAt(body.mob().position(), order.destination().block(level)))
                .isPresent();
        }

        boolean holding() {
            return people.stream()
                .allMatch(
                body ->
                    commands.current(body.id())
                        .filter(
                        order ->
                            order.status() == ResidentCommands.Status.HOLDING
                                && Reach.standingAt(body.mob().position(), order.destination().block(level)))
                        .isPresent());
        }

        void assertAtDestinations(UnitGroup group) {
            helper.assertTrue(
                people.stream()
                .allMatch(
                body ->
                    Reach.standingAt(
                        body.mob().position(),
                        group.destinations().get(body.id()).block(level))),
                "the whole squad physically occupies its slots");
        }

        void close() {
            simulation.close();
            people.forEach(body -> body.mob().discard());
            colony.raze();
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
