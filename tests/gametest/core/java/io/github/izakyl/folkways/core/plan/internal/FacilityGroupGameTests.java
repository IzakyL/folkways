package io.github.izakyl.folkways.core.plan.internal;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.card.net.CardStatus;
import io.github.izakyl.folkways.core.card.net.GroupPress;
import io.github.izakyl.folkways.core.card.net.GroupPressFixture;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.colony.internal.ColonyRegistry;
import io.github.izakyl.folkways.core.facility.api.Access;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.Inherited;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FacilityGroupGameTests {
    private static final ResourceLocation ICON = ResourceLocation.withDefaultNamespace("wheat");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(FacilityGroupGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void validationAndCycles(GameTestHelper helper) {
        var colony = new ColonyData().works();
        for (String invalid : List.of("  ", "a\nb", "§1farm", "a".repeat(FacilityGroups.MAX_NAME + 1))) {
            helper.assertTrue(FacilityGroups.create(colony, invalid, Optional.empty(), Optional.empty()).isEmpty(),
                "invalid group name rejected");
        }
        for (String invalid : List.of("air", "no_such_item")) {
            helper.assertTrue(FacilityGroups.create(colony, "Farm",
                Optional.of(ResourceLocation.withDefaultNamespace(invalid)), Optional.empty()).isEmpty(),
                "invalid item rejected");
        }
        UUID root = create(colony, " City ", Optional.empty());
        UUID child = create(colony, "District", Optional.of(root));
        UUID other = create(colony, "Other", Optional.empty());
        UUID leaf = child;
        for (int depth = 3; depth <= FacilityGroups.MAX_DEPTH; depth++) {
            leaf = create(colony, "Level " + depth, Optional.of(leaf));
        }
        var before = FacilityGroups.read(colony);
        helper.assertTrue(before.path(child).equals("City / District"), "trimmed name and display path");
        for (UUID parent : List.of(root, child, UUID.randomUUID(), other)) {
            helper.assertTrue(!FacilityGroups.edit(colony, root, "Changed", Optional.empty(), Optional.of(parent)),
                "reject cycles, missing parents and moves that push a descendant past the limit");
        }
        helper.assertTrue(FacilityGroups.create(colony, "Too deep", Optional.empty(), Optional.of(leaf)).isEmpty()
            && FacilityGroups.read(colony) == before, "failed changes leave the cached snapshot intact");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void deletionPromotesMembersAndChildren(GameTestHelper helper) {
        try (var f = new Farms(helper)) {
            var colony = f.colony;
            UUID city = create(colony, "City", Optional.empty());
            UUID district = create(colony, "District", Optional.of(city));
            UUID house = create(colony, "House", Optional.of(district));
            f.assign(f.first, Optional.of(district));
            f.bind(district);
            helper.assertTrue(FacilityGroups.delete(colony, district), "delete district");
            var groups = FacilityGroups.read(colony);
            helper.assertTrue(groups.groupOf(f.first).orElseThrow().id().equals(city)
                && groups.path(house).equals("City / House"), "members and children move up");
            helper.assertTrue(Operators.read(colony).own(f.resident, false).equals(Optional.of(Access.NONE))
                && !f.allows(f.first) && !f.allows(f.second), "deleting the only group listed never lifts the limit");
            FacilityGroups.delete(colony, city);
            var top = FacilityGroups.read(colony);
            helper.assertTrue(top.groupOf(f.first).isEmpty() && top.path(house).equals("House"),
                "deleting root ungroups members and promotes children");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aListedGroupTakesInWhateverLiesInItAtTheTime(GameTestHelper helper) {
        try (var f = new Farms(helper)) {
            var colony = f.colony;
            UUID root = create(colony, "City", Optional.empty());
            UUID child = create(colony, "District", Optional.of(root));
            f.assign(f.first, Optional.of(child));
            f.bind(root);
            helper.assertTrue(f.allows(f.first) && !f.allows(f.second), "a group inside the listed one is taken in");
            f.assign(f.second, Optional.of(root));
            helper.assertTrue(f.allows(f.second), "a new member is taken in");
            FacilityGroups.edit(colony, child, "District", Optional.empty(), Optional.empty());
            helper.assertTrue(!f.allows(f.first), "a group moved out takes its members along");
            f.assign(f.second, Optional.empty());
            helper.assertTrue(!f.allows(f.second), "an emptied group still limits");
            helper.assertTrue(Operators.toggle(colony, f.resident, false, f.first, false, true)
                && f.allows(f.first) && !f.allows(f.second), "single facilities stand beside groups");
            helper.assertTrue(Operators.toggle(colony, f.resident, false, f.first, false, false)
                && Operators.toggle(colony, f.resident, false, root, true, false)
                && Operators.read(colony).own(f.resident, false).equals(Optional.of(Access.NONE)) && !f.allows(f.first),
                "taking the last entry off leaves nothing allowed");
            helper.assertTrue(Operators.set(colony, f.resident, false, Optional.of(Access.OPEN))
                && Operators.toggle(colony, f.resident, false, f.first, false, true) && f.allows(f.second),
                "a list filled while its limit is off does not hold yet");
            Access filled = Operators.read(colony).own(f.resident, false).orElseThrow();
            helper.assertTrue(Operators.set(colony, f.resident, false, Optional.of(filled.limit(true)))
                && f.allows(f.first) && !f.allows(f.second), "turning the limit on puts the list in force");
            helper.assertTrue(Operators.set(colony, f.resident, false, Optional.of(filled.limit(false)))
                && f.allows(f.second) && Operators.read(colony).own(f.resident, false).orElseThrow().members()
                    .equals(Set.of(f.first)), "turning it off lets everything in and keeps the list");
            helper.assertTrue(Operators.set(colony, f.resident, false, Optional.empty()) && f.allows(f.first)
                && Operators.read(colony).residents().isEmpty(), "following again lifts the limit");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void bothSidesInheritAndMustAgree(GameTestHelper helper) {
        try (var f = new Farms(helper)) {
            var colony = f.colony;
            UUID city = create(colony, "City", Optional.empty());
            UUID district = create(colony, "District", Optional.of(city));
            UUID crew = ResidentGroups.create(colony, "Crew", Optional.empty(), Optional.empty()).orElseThrow();
            f.assign(f.first, Optional.of(district));
            ResidentGroups.assign(colony, Set.of(f.resident), Optional.of(crew));
            var everywhere = Operators.read(colony);
            helper.assertTrue(everywhere.access(f.first, true).equals(new Inherited<>(Access.OPEN, GroupTree.COLONY)),
                "with nothing set everyone is taken");
            helper.assertTrue(!Operators.set(colony, GroupTree.COLONY, true, Optional.of(Access.NONE))
                && Operators.read(colony) == everywhere, "facilities have no level for the whole colony");
            Operators.set(colony, f.second, true, Optional.of(Access.NONE));
            Operators.set(colony, city, true, Optional.of(Access.only(Set.of(), Set.of(crew))));
            helper.assertTrue(f.allows(f.first) && !f.allows(f.second)
                && Operators.read(colony).access(f.first, true).from().equals(city),
                "a facility follows the nearest group around it that sets a list");
            Operators.set(colony, crew, false, Optional.of(Access.only(Set.of(f.second), Set.of())));
            helper.assertTrue(!f.allows(f.first) && !f.allows(f.second), "one side alone is not enough");
            helper.assertTrue(Operators.toggle(colony, f.resident, false, f.first, false, true)
                && Operators.read(colony).own(f.resident, false)
                    .equals(Optional.of(Access.only(Set.of(f.first, f.second), Set.of())))
                && Operators.read(colony).own(crew, false).equals(Optional.of(Access.only(Set.of(f.second), Set.of()))),
                "the first change to a list starts from what held there and leaves the level above alone");
            helper.assertTrue(f.allows(f.first), "both sides agree");
            Operators.set(colony, f.second, true, Optional.of(Access.OPEN));
            helper.assertTrue(f.allows(f.second), "a facility can be opened to everyone again");
            var before = Operators.read(colony);
            helper.assertTrue(!Operators.set(colony, UUID.randomUUID(), true, Optional.of(Access.OPEN))
                && !Operators.toggle(colony, f.first, true, UUID.randomUUID(), false, true)
                && !Operators.toggle(colony, f.first, true, district, true, true)
                && Operators.read(colony) == before, "unknown levels, members and groups of the other side are refused");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void reloadAndAuthoritativeRemoval(GameTestHelper helper) {
        try (var f = new Farms(helper)) {
            var colony = f.colony;
            UUID root = create(colony, "City", Optional.empty());
            UUID farm = create(colony, "Farms", Optional.of(root));
            f.assign(f.first, Optional.of(farm));
            f.bind(farm);
            UUID absent = UUID.randomUUID();
            helper.assertTrue(!FacilityGroups.assign(colony, Set.of(f.first, absent), Optional.of(root))
                && !FacilityGroups.label(colony, absent, Optional.of("Missing"), Optional.empty()),
                "absent facilities rejected atomically");
            helper.assertTrue(FacilityGroups.label(colony, f.first, Optional.of(" Field "), Optional.of(ICON)),
                "custom label saved");
            var server = helper.getLevel().getServer();
            var status = CardStatus.of(server, colony, Operations.find(colony, f.first).orElseThrow());
            var identity = status.identity().orElseThrow();
            helper.assertTrue(status.title().getString().equals("Field") && identity.shownIcon().equals(ICON)
                && identity.groupPath().equals("City / Farms"), "card carries label and group path");

            var data = ColonyRegistry.get(server).find(colony.id()).orElseThrow();
            var saved = Reader.of(data.save(new CompoundTag())).child("keeps").orElseThrow();
            var restored = new ColonyData().works();
            for (String key : List.of("folkways_core:facility_groups", "folkways_core:operators")) {
                restored.keep(ResourceLocation.parse(key), saved.blob(key).orElseThrow());
            }
            var groups = FacilityGroups.read(restored);
            helper.assertTrue(groups.equals(FacilityGroups.read(colony))
                && List.copyOf(groups.groups().keySet()).equals(List.of(root, farm))
                && Operators.read(restored).permissions(f.resident).allows(f.first)
                && !Operators.read(restored).permissions(f.resident).allows(f.second),
                "ordered groups, labels and lists survive reload without facilities");
            ColonyFront.of(colony).erase(f.first);
            var pruned = FacilityGroups.read(colony);
            helper.assertTrue(!pruned.labels().containsKey(f.first) && pruned.groupOf(f.first).isEmpty()
                && !f.allows(f.second), "facility deletion prunes membership and label, preserving the list");
            colony.release(f.held, ClaimRelease.LET_GO);
            helper.assertTrue(Operators.read(colony).residents().isEmpty(), "departure removes the resident's list");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void authorizedPressAndMalformedEdit(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "farm_keeper"));
        var colony = Charters.found(player, "Press");
        try {
            CompoundTag create = new CompoundTag();
            create.putString("op", "create");
            create.putString("name", "Farm");
            var denied = GroupPressFixture.press(player, new GroupPress(1, colony.id(), GroupScope.FACILITY, create));
            helper.assertTrue(!denied.ok() && denied.groups().isEmpty(), "must choose the colony first");
            player.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.of(colony.id()));
            var reply = GroupPressFixture.press(player, new GroupPress(2, colony.id(), GroupScope.FACILITY, create));
            helper.assertTrue(reply.ok() && reply.groups().size() == 1, "press returns the created group");
            CompoundTag edit = new CompoundTag();
            edit.putString("op", "edit");
            edit.putUUID("group", reply.groups().getCompound(0).getUUID("id"));
            edit.putString("name", "Changed");
            edit.putString("parent", "invalid");
            var refused = GroupPressFixture.press(player, new GroupPress(3, colony.id(), GroupScope.FACILITY, edit));
            helper.assertTrue(!refused.ok() && refused.groups().equals(reply.groups()),
                "malformed optional UUID refuses the whole edit and returns unchanged groups");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void membershipRefitsPlan(GameTestHelper helper) {
        var solver = new PlanningFixture.Rounds();
        try (var f = new Farms(helper)) {
            UUID group = create(f.colony, "Farm", Optional.empty());
            f.assign(f.first, Optional.of(group));
            f.bind(group);
            var work = FacilityOperatorGameTests.work(f.plan).atFacility(f.second);
            var now = f.plan.situation(new Stock(List.of(), Map.of()), List.of());
            var hand = f.plan.crew.hands().getFirst();
            var before = solver.solve(now, FacilityOperatorGameTests.crew(Operators.read(f.colony), hand),
                List.of(work), List.of(), 0);
            helper.assertTrue(!FacilityOperatorGameTests.takes(before, f.resident, work), "work blocked before move");
            f.assign(f.second, Optional.of(group));
            var after = solver.solve(now, FacilityOperatorGameTests.crew(Operators.read(f.colony), hand),
                List.of(work), List.of(), 100);
            helper.assertTrue(FacilityOperatorGameTests.takes(after, f.resident, work), "same work granted after move");
        } finally {
            solver.closed();
        }
        helper.succeed();
    }

    private static UUID create(Colony colony, String name, Optional<UUID> parent) {
        return FacilityGroups.create(colony, name, Optional.of(ICON), parent).orElseThrow();
    }

    static final class Farms implements AutoCloseable {
        final GameTestHelper helper;
        final PlanningFixture plan;
        final Colony colony;
        final UUID resident;
        final UUID held;
        final UUID first;
        final UUID second;

        Farms(GameTestHelper helper) {
            this.helper = helper;
            plan = new PlanningFixture(helper);
            var level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            var body = plan.worker.body();
            resident = body.getUUID();
            body.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO)));
            level.addFreshEntity(body);
            held = colony.hold(PersonBody.ID, Claimed.Entity.of(body)).orElseThrow().id();
            first = farm(BlockPos.ZERO);
            second = farm(BlockPos.ZERO.east());
        }

        private UUID farm(BlockPos pos) {
            return ColonyFront.of(colony).addZone(helper.getLevel(),
                ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "farm"),
                Set.of(helper.absolutePos(pos)), ColonySettings.empty()).orElseThrow().id();
        }

        void assign(UUID facility, Optional<UUID> group) {
            helper.assertTrue(FacilityGroups.assign(colony, Set.of(facility), group), "facility assigned");
        }

        void bind(UUID group) {
            helper.assertTrue(Operators.set(colony, resident, false,
                Optional.of(Access.only(Set.of(), Set.of(group)))), "resident limited to the group");
        }

        boolean allows(UUID facility) {
            return Operators.read(colony).permissions(resident).allows(facility);
        }

        @Override
        public void close() {
            ColonyFront.forget(colony.id());
            colony.raze();
            plan.worker.body().discard();
        }
    }
}
