package io.github.izakyl.folkways.core.plan.internal;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.card.net.GroupPress;
import io.github.izakyl.folkways.core.card.net.GroupPressFixture;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.colony.internal.ColonyRegistry;
import io.github.izakyl.folkways.core.facility.api.Access;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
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
public final class ResidentGroupGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ResidentGroupGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void nestingAndPromotion(GameTestHelper helper) {
        try (var f = new FacilityGroupGameTests.Farms(helper)) {
            var colony = f.colony;
            UUID root = create(colony, " Village ", Optional.empty());
            UUID crew = create(colony, "Crew", Optional.of(root));
            UUID shift = create(colony, "Day", Optional.of(crew));
            helper.assertTrue(!ResidentGroups.edit(colony, root, "Village", Optional.empty(), Optional.of(shift))
                && ResidentGroups.create(colony, " ", Optional.empty(), Optional.empty()).isEmpty(),
                "cycles and blank names rejected");
            helper.assertTrue(ResidentGroups.assign(colony, Set.of(f.resident), Optional.of(crew))
                && Operators.set(colony, f.first, true, Optional.of(Access.only(Set.of(), Set.of(crew)))), "list the crew");
            helper.assertTrue(!ResidentGroups.assign(colony, Set.of(f.resident, UUID.randomUUID()), Optional.of(root))
                && ResidentGroups.read(colony).groups().get(crew).members().contains(f.resident),
                "a nonresident rejects the entire move");
            helper.assertTrue(ResidentGroups.delete(colony, crew), "delete crew");
            var groups = ResidentGroups.read(colony);
            helper.assertTrue(groups.groupOf(f.resident).orElseThrow().id().equals(root)
                && groups.path(shift).equals("Village / Day"), "members and children promoted");
            helper.assertTrue(Operators.read(colony).own(f.first, true).equals(Optional.of(Access.NONE))
                && !f.allows(f.first), "deleting the last group listed leaves the facility taking nobody");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aListedGroupTakesInThoseInsideIt(GameTestHelper helper) {
        var level = helper.getLevel();
        var body = PersonBody.RESIDENT.get().create(level);
        try (var f = new FacilityGroupGameTests.Farms(helper)) {
            var colony = f.colony;
            body.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO)));
            level.addFreshEntity(body);
            colony.hold(PersonBody.ID, Claimed.Entity.of(body)).orElseThrow();
            UUID other = body.getUUID();
            UUID root = create(colony, "Crew", Optional.empty());
            UUID child = create(colony, "Day", Optional.of(root));
            ResidentGroups.assign(colony, Set.of(f.resident), Optional.of(child));
            helper.assertTrue(Operators.set(colony, f.first, true, Optional.of(Access.only(Set.of(), Set.of(root))))
                && f.allows(f.first) && !Operators.read(colony).permissions(other).allows(f.first),
                "a group inside the listed one is taken in");
            var before = Operators.read(colony).permissions(other);
            ResidentGroups.assign(colony, Set.of(other), Optional.of(root));
            helper.assertTrue(!before.equals(Operators.read(colony).permissions(other))
                && !before.allows(f.first) && Operators.read(colony).permissions(other).allows(f.first),
                "moving in refits permissions");
            ResidentGroups.assign(colony, Set.of(f.resident, other), Optional.empty());
            helper.assertTrue(!f.allows(f.first) && !Operators.read(colony).permissions(other).allows(f.first),
                "an emptied group takes nobody");
            helper.assertTrue(Operators.toggle(colony, f.first, true, other, false, true)
                && Operators.read(colony).permissions(other).allows(f.first) && !f.allows(f.first),
                "single residents stand beside groups");
            ResidentGroups.assign(colony, Set.of(f.resident), Optional.of(root));
            helper.assertTrue(f.allows(f.first), "listing a resident left the group listed");
        } finally {
            body.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void reloadAndDeparture(GameTestHelper helper) {
        try (var f = new FacilityGroupGameTests.Farms(helper)) {
            var colony = f.colony;
            UUID root = create(colony, "Crew", Optional.empty());
            UUID child = create(colony, "Day", Optional.of(root));
            ResidentGroups.assign(colony, Set.of(f.resident), Optional.of(child));
            Operators.set(colony, f.first, true, Optional.of(Access.only(Set.of(), Set.of(child))));
            var data = ColonyRegistry.get(helper.getLevel().getServer()).find(colony.id()).orElseThrow();
            var saved = Reader.of(data.save(new CompoundTag())).child("keeps").orElseThrow();
            var restored = new ColonyData().works();
            for (String key : List.of("folkways_core:resident_groups", "folkways_core:operators")) {
                restored.keep(ResourceLocation.parse(key), saved.blob(key).orElseThrow());
            }
            var groups = ResidentGroups.read(restored);
            helper.assertTrue(groups.equals(ResidentGroups.read(colony))
                && List.copyOf(groups.groups().keySet()).equals(List.of(root, child))
                && Operators.read(restored).permissions(f.resident).allows(f.first)
                && !Operators.read(restored).permissions(UUID.randomUUID()).allows(f.first),
                "order, icons, membership and lists survive reload without loaded residents");
            colony.release(f.held, ClaimRelease.LET_GO);
            helper.assertTrue(ResidentGroups.read(colony).groupOf(f.resident).isEmpty() && !f.allows(f.first),
                "departure prunes membership but keeps the list");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void residentPressValidation(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "crew_keeper"));
        var colony = Charters.found(player, "Crew");
        try {
            CompoundTag create = new CompoundTag();
            create.putString("op", "create");
            create.putString("name", "Day");
            var press = new GroupPress(1, colony.id(), GroupScope.RESIDENT, create);
            helper.assertTrue(!GroupPressFixture.press(player, press).ok(), "unchosen colony denied");
            player.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.of(colony.id()));
            var reply = GroupPressFixture.press(player, press);
            helper.assertTrue(reply.ok() && reply.groups().size() == 1, "resident group created");
            UUID id = reply.groups().getCompound(0).getUUID("id");
            CompoundTag edit = new CompoundTag();
            edit.putString("op", "edit");
            edit.putUUID("group", id);
            edit.putString("name", "Night");
            edit.putString("icon", "Invalid");
            CompoundTag assign = new CompoundTag();
            assign.putString("op", "assign");
            assign.putUUID("group", id);
            var residents = new ListTag();
            residents.add(new CompoundTag());
            assign.put("residents", residents);
            long request = 2;
            for (CompoundTag action : List.of(edit, assign)) {
                var refused = GroupPressFixture.press(player, new GroupPress(request++, colony.id(),
                    GroupScope.RESIDENT, action));
                helper.assertTrue(!refused.ok() && refused.groups().equals(reply.groups()),
                    "malformed packet leaves resident groups unchanged");
            }
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void pressesSetLevelsOfEitherSide(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "level_keeper"));
        var colony = Charters.found(player, "Levels");
        try {
            player.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.of(colony.id()));
            UUID crew = create(colony, "Crew", Optional.empty());
            UUID yard = FacilityGroups.create(colony, "Yard", Optional.empty(), Optional.empty()).orElseThrow();
            CompoundTag limit = action("access", yard);
            limit.putString("mode", "limited");
            CompoundTag list = action("list_entry", yard);
            list.putUUID("entry", crew);
            list.putBoolean("whole", true);
            list.putBoolean("on", true);
            helper.assertTrue(press(player, colony, GroupScope.FACILITY, limit)
                && press(player, colony, GroupScope.FACILITY, list), "the yard takes only the crew");
            helper.assertValueEqual(Operators.read(colony).own(yard, true),
                Optional.of(Access.only(Set.of(), Set.of(crew))), "the scope of the press is the side that is set");
            list.putUUID("scope", GroupTree.COLONY);
            helper.assertFalse(press(player, colony, GroupScope.FACILITY, list), "there is no list for all facilities");
            helper.assertFalse(press(player, colony, GroupScope.RESIDENT, list), "a resident lists facilities, not crews");
            limit.putString("mode", "open");
            helper.assertTrue(press(player, colony, GroupScope.FACILITY, limit) && Operators.read(colony)
                .own(yard, true).equals(Optional.of(new Access(false, Set.of(), Set.of(crew)))),
                "the switch turned off keeps the list");
            limit.putString("mode", "follow");
            helper.assertTrue(press(player, colony, GroupScope.FACILITY, limit)
                && Operators.read(colony).facilities().isEmpty(), "following drops the list");
            limit.putString("mode", "sideways");
            helper.assertFalse(press(player, colony, GroupScope.FACILITY, limit), "an unknown mode is refused");

            CompoundTag engage = action("setting", crew);
            engage.putString("key", "engage");
            engage.put("value", new CompoundTag());
            helper.assertTrue(press(player, colony, GroupScope.RESIDENT, engage)
                && !ResidentSettings.read(colony).engage(crew).value(), "the crew is set to flee");
            helper.assertFalse(press(player, colony, GroupScope.FACILITY, engage), "facilities have no such setting");
            engage.remove("value");
            helper.assertTrue(press(player, colony, GroupScope.RESIDENT, engage)
                && ResidentSettings.read(colony).own(crew).equals(ResidentSettings.Level.FOLLOW),
                "a setting without a value follows again");
            WorkingHours night = new WorkingHours(12500, 23500);
            CompoundTag hours = action("setting", crew);
            hours.putString("key", "hours");
            for (int end : List.of(12500, 13000, 13501, 12000, 24000, -500)) {
                CompoundTag invalid = night.save();
                invalid.putInt("end", end);
                hours.put("value", invalid);
                helper.assertFalse(press(player, colony, GroupScope.RESIDENT, hours), "invalid end tick refused: " + end);
            }
            hours.put("value", WorkingHours.INHERIT.save());
            helper.assertFalse(press(player, colony, GroupScope.RESIDENT, hours), "following is asked for by sending nothing");
            hours.put("value", night.save());
            helper.assertTrue(press(player, colony, GroupScope.RESIDENT, hours)
                && ResidentSettings.read(colony).own(crew).hours().equals(Optional.of(night)), "the crew works across midnight");
            CompoundTag equipment = action("setting", crew);
            equipment.putString("key", "equipment");
            CompoundTag unknown = new CompoundTag();
            unknown.putUUID("profile", UUID.randomUUID());
            equipment.put("value", unknown);
            helper.assertFalse(press(player, colony, GroupScope.RESIDENT, equipment), "an unknown profile is refused");
            equipment.put("value", new CompoundTag());
            helper.assertTrue(press(player, colony, GroupScope.RESIDENT, equipment)
                && ResidentSettings.read(colony).own(crew).equipment().equals(Optional.of(Optional.empty())),
                "no profile is a choice of its own");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    private static CompoundTag action(String op, UUID scope) {
        CompoundTag tag = new CompoundTag();
        tag.putString("op", op);
        tag.putUUID("scope", scope);
        return tag;
    }

    private static long request;

    private static boolean press(ServerPlayer player, Colony colony, GroupScope scope, CompoundTag action) {
        return GroupPressFixture.press(player, new GroupPress(++request, colony.id(), scope, action.copy())).ok();
    }

    private static UUID create(Colony colony, String name, Optional<UUID> parent) {
        return ResidentGroups.create(colony, name, Optional.of(ResourceLocation.withDefaultNamespace("wheat")), parent)
            .orElseThrow();
    }
}
