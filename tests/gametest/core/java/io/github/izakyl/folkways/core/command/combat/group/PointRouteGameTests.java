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
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
public final class PointRouteGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(PointRouteGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void twoResidentsFollowUsefulPartialPathsAcrossOpenGrass(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        List<Body> people = scene.people();
        WorldPos goal = scene.at(19, 1, 10);
        // Keep the mandatory click beyond the navigator's horizon while every internal leg
        // remains nearby. This reproduces the 64-block navigator / 128-block command mismatch.
        people.forEach(body -> body.mob().getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(8));
        helper.startSequence()
            .thenIdle(5)
            .thenExecute(
            () -> {
                var partial =
                    people.getFirst()
                    .mob()
                    .getNavigation()
                    .createPath(Set.of(goal.block(scene.level)), 0);
                helper.assertTrue(
                    partial != null && !partial.canReach() && partial.getNodeCount() > 1,
                    "the fixture must offer useful nodes without reaching the distant mandatory click");
                scene.groups.commandSelectionPoints(people, List.of(goal), -1, false);
            })
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    scene.group().routeComplete(),
                    "both residents finish the distant click and its dwell; phase="
                    + scene.group().phase()))
            .thenExecute(
            () -> {
                helper.assertTrue(
                    scene.group().captain().orElseThrow().equals(goal),
                    "partial paths never skip the click");
                helper.assertTrue(scene.group().failedMembers().isEmpty(),
                    "neither resident fails while following useful partial paths");
                scene.assertAtSlots();
                helper.assertTrue(
                    people.stream()
                    .allMatch(
                    body ->
                        scene.commands.current(body.id()).orElseThrow().mode()
                            == ResidentCommands.Mode.HOLD),
                    "ordinary travel remains controlled HOLD at its final stop");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void temporarilyAirborneMemberRetainsItsRoute(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        List<Body> people = scene.people();
        scene.groups.commandSelectionPoints(people, List.of(scene.at(19, 1, 10)), -1, false);
        UnitGroup group = scene.group();
        people.getFirst().mob().setOnGround(false);
        group.tick();
        helper.assertTrue(
            group.commandId().isPresent() && group.failedMembers().isEmpty(),
            "one temporarily unavailable ground path retains the current command for a later tick");
        people.getFirst().mob().setOnGround(true);
        helper.startSequence()
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    group.routeComplete(),
                    "the normal runner resumes after ground navigation becomes available"))
            .thenExecute(scene::assertAtSlots)
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 2800)
    public static void blockedRouteEndsWithAReasonAndOwnedMembershipCanAcceptAReplacement(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        List<Body> people = scene.people();
        for (int y = 1; y <= 3; y++) {
            // The surrounding flat GameTest world makes a single wall bypassable. Enclose
            // the target on all four sides while keeping several safe interior assembly cells.
            for (int z = 5; z <= 15; z++) {
                helper.setBlock(new BlockPos(14, y, z), Blocks.STONE);
                helper.setBlock(new BlockPos(21, y, z), Blocks.STONE);
            }
            for (int x = 14; x <= 21; x++) {
                helper.setBlock(new BlockPos(x, y, 5), Blocks.STONE);
                helper.setBlock(new BlockPos(x, y, 15), Blocks.STONE);
            }
        }
        scene.groups.commandSelectionPoints(people, List.of(scene.at(19, 1, 10)), -1, false);
        UnitGroup group = scene.group();
        helper.startSequence()
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    group.phase() == UnitGroup.Phase.IDLE && group.commandId().isEmpty(),
                    "a blocked mandatory point must end the command after bounded recovery"))
            .thenExecute(
            () -> {
                helper.assertTrue(
                    group.endReason() == UnitGroup.EndReason.ROUTE_NO_PATH
                    || group.endReason() == UnitGroup.EndReason.ROUTE_MEMBER_BLOCKED
                    || group.endReason() == UnitGroup.EndReason.ROUTE_TIMED_OUT,
                    "route failure reports its specific bounded failure category");
                helper.assertTrue(
                    !group.failedMembers().isEmpty() && !group.routeComplete(),
                    "the failure identifies affected members and never reports the click complete");
                helper.assertTrue(
                    people.stream()
                    .allMatch(
                    body -> scene.groups.ofResident(body.id()).orElseThrow() == group),
                    "route failure keeps actual squad membership for a replacement command");
                scene.groups.commandSelectionPoints(people, List.of(scene.at(5, 1, 10)), -1, false);
            })
            .thenWaitUntil(
            () ->
                helper.assertTrue(
                    scene.group() == group && group.routeComplete(), "the same squad completes a new nearby command"))
            .thenExecute(scene::assertAtSlots)
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1800)
    public static void retainedMissingMemberResumesItsOwnRouteWhenItReturns(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        List<Body> people = scene.people();
        WorldPos first = scene.at(12, 1, 10);
        WorldPos second = scene.at(19, 1, 10);
        scene.groups.appendSelectionPoint(people, first, false);
        scene.groups.appendSelectionPoint(people, second, false);
        UnitGroup group = scene.group();
        var generation = group.pointCommandId();
        CompoundTag saved = new CompoundTag();
        Body away = people.getLast();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(scene.holdingNear(away, first),
                "the second member reaches its first stop"))
            .thenExecute(() -> {
                away.mob().save(saved);
                away.mob().remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            })
            .thenWaitUntil(() -> helper.assertTrue(scene.holdingNear(people.getFirst(), second),
                "the loaded member reaches the second stop without waiting for the unloaded member"))
            .thenExecute(() -> {
                helper.assertTrue(group.members().contains(away.id()) && group.missing().equals(Set.of(away.id())),
                    "the temporarily unloaded resident remains an actual member");
                Body returned = (Body) EntityType.loadEntityRecursive(saved, scene.level, entity -> entity);
                scene.bodies.set(1, returned);
                scene.level.addFreshEntity(returned.mob());
            })
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete() && scene.allAtSlots(),
                "the returned member finishes its own route"))
            .thenExecute(() -> {
                helper.assertTrue(group.pointCommandId().equals(generation) && group.failedMembers().isEmpty(),
                    "the same command finishes without losing a member");
                scene.assertAtSlots();
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 2800)
    public static void trappedFirstMemberCannotBlockAnotherMembersQueue(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        List<Body> people = scene.people();
        Body trapped = people.getFirst();
        Body free = people.getLast();
        for (BlockPos cell : BlockPos.betweenClosed(1, 1, 7, 3, 3, 9)) {
            if (cell.getY() == 3 || cell.getX() != 2 || cell.getZ() != 8) {
                helper.setBlock(cell, Blocks.STONE);
            }
        }
        WorldPos first = scene.at(10, 1, 16);
        WorldPos second = scene.at(19, 1, 8);
        scene.groups.appendSelectionPoint(people, first, false);
        scene.groups.appendSelectionPoint(people, second, false);
        UnitGroup group = scene.group();
        var generation = group.pointCommandId();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(scene.holdingNear(free, first),
                "the free member visits the first point despite the trapped first member"))
            .thenWaitUntil(() -> helper.assertTrue(scene.holdingNear(free, second),
                "the free member independently advances to the second point"))
            .thenWaitUntil(() -> helper.assertTrue(group.failedMembers().equals(Set.of(trapped.id())),
                "only the trapped member exhausts recovery"))
            .thenExecute(() -> {
                helper.assertTrue(scene.holdingNear(free, second) && group.pointCommandId().equals(generation),
                    "recovery preserves the healthy member's destination and command");
                helper.assertTrue(group.members().size() == 2 && scene.groups.ofResident(free.id()).orElseThrow() == group,
                    "the two members keep their squad");
            })
            .thenExecute(() -> scene.groups.appendSelectionPoint(people, scene.at(12, 1, 6), false))
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete() && scene.holdingNear(free, scene.at(12, 1, 6)),
                "a later click extends the surviving route despite the other member's failure"))
            .thenSucceed();
    }

    private static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final Colony colony;
        final ResidentCommands commands;
        final UnitGroups groups;
        final LaborFixture simulation;
        final List<Body> bodies = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            commands = ResidentCommands.of(colony);
            groups = UnitGroups.of(colony);
            simulation = new LaborFixture(colony, level);
            for (int x = 0; x < 22; x++) {
                for (int z = 0; z < 22; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
                }
            }
            helper.onEachTick(simulation::tick);
            Cleanup.on(helper, this::close);
        }

        WorldPos at(int x, int y, int z) {
            return WorldPos.of(level, helper.absolutePos(new BlockPos(x, y, z)));
        }

        List<Body> people() {
            for (int z : new int[] {8, 10}) {
                Body body = PersonBody.RESIDENT.get().create(level);
                BlockPos cell = at(2, 1, z).block(level);
                body.mob().moveTo(cell.getX() + .5, cell.getY(), cell.getZ() + .5);
                body.mob().setOnGround(true);
                level.addFreshEntity(body.mob());
                colony.hold(PersonContent.ID, Claimed.Entity.of(body.mob())).orElseThrow();
                body.joinColony(colony.id());
                arm(colony, body, "Melee", ItemSpec.of(Tags.Items.MELEE_WEAPON_TOOLS));
                bodies.add(body);
            }
            return List.copyOf(bodies);
        }

        UnitGroup group() {
            return groups.ofResident(bodies.getFirst().id()).orElseThrow();
        }

        boolean holdingNear(Body body, WorldPos point) {
            return commands.current(body.id())
                .filter(order -> order.status() == ResidentCommands.Status.HOLDING
                    && order.destination().cell().distSqr(point.cell()) <= 9
                    && Reach.standingAt(body.mob().position(), order.destination().block(level)))
                .isPresent();
        }

        boolean allAtSlots() {
            return bodies.stream()
                .allMatch(
                body ->
                    commands.current(body.id())
                        .filter(
                        order ->
                            order.status() == ResidentCommands.Status.HOLDING
                                && Reach.standingAt(
                                body.mob().position(),
                                order.destination().block(level)))
                        .isPresent());
        }

        void assertAtSlots() {
            helper.assertTrue(allAtSlots(), "every member physically holds its own final slot");
            helper.assertValueEqual(
                new HashSet<>(group().destinations().values()).size(), bodies.size(), "final slots are distinct");
        }

        void close() {
            simulation.close();
            bodies.forEach(body -> body.mob().discard());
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
