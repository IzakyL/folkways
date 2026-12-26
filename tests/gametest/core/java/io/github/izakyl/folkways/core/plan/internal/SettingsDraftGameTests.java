package io.github.izakyl.folkways.core.plan.internal;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.card.net.GroupPress;
import io.github.izakyl.folkways.core.card.net.GroupPressFixture;
import io.github.izakyl.folkways.core.card.net.GroupReply;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.facility.api.Access;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft;
import io.github.izakyl.folkways.core.front.engine.operation.WorkLevel;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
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
public final class SettingsDraftGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SettingsDraftGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aDraftWaitsUntilItIsSaved(GameTestHelper helper) {
        try (var f = new Book(helper)) {
            f.press("create", tag -> tag.putString("name", "Crew"));
            UUID crew = ResidentGroups.read(f.view()).groups().keySet().iterator().next();
            f.assign(GroupScope.RESIDENT, f.resident, Optional.of(crew));
            f.engage(crew, Optional.of(false));
            f.press(GroupScope.FACILITY, "access", tag -> {
                tag.putUUID("scope", f.first);
                tag.putString("mode", "limited");
            });
            helper.assertTrue(ResidentGroups.read(f.colony).groups().isEmpty()
                && ResidentSettings.read(f.colony).engage(f.resident).value()
                && Operators.read(f.colony).facilities().isEmpty(), "the colony has taken nothing yet");
            helper.assertTrue(!ResidentSettings.read(f.view()).engage(f.resident).value()
                && Operators.read(f.view()).own(f.first, true).equals(Optional.of(Access.NONE)),
                "the pages already show a new group's settings reaching the resident put in it");
            var review = f.press("review", tag -> { }).detail();
            helper.assertValueEqual(review.getList("lines", Tag.TAG_COMPOUND).size(), 4, "a line for each change");
            helper.assertTrue(review.getList("effects", Tag.TAG_COMPOUND).toString().contains("folkways.effects.deserted"),
                "a facility left with nobody is told of");
            helper.assertValueEqual(f.count(), 4, "what the book says is waiting");
            helper.assertTrue(f.press("save", tag -> { }).detail().getList("skipped", Tag.TAG_COMPOUND).isEmpty(),
                "everything could be saved");
            helper.assertTrue(ResidentGroups.read(f.colony).groupOf(f.resident).orElseThrow().id().equals(crew)
                && !ResidentSettings.read(f.colony).engage(f.resident).value()
                && Operators.read(f.colony).own(f.first, true).equals(Optional.of(Access.NONE)), "saved all at once");
            helper.assertValueEqual(f.count(), 0, "nothing is left waiting");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void onlyWhereItEndsUpCounts(GameTestHelper helper) {
        try (var f = new Book(helper)) {
            UUID crew = ResidentGroups.create(f.colony, "Crew", Optional.empty(), Optional.empty()).orElseThrow();
            f.engage(crew, Optional.of(false));
            f.engage(crew, Optional.empty());
            f.assign(GroupScope.RESIDENT, f.resident, Optional.of(crew));
            f.assign(GroupScope.RESIDENT, f.resident, Optional.empty());
            f.press("create", tag -> tag.putString("name", "Brief"));
            UUID brief = ResidentGroups.read(f.view()).groups().keySet().stream().filter(id -> !id.equals(crew))
                .findFirst().orElseThrow();
            f.press("delete", tag -> tag.putUUID("group", brief));
            helper.assertValueEqual(f.count(), 0, "changes taken back leave nothing to save");
            // Turned over one group's cell again and again, each step counts from the one before.
            for (int notch = 0; notch < 3; notch++) {
                f.work(crew, "rank", 1);
            }
            f.name(crew, "Night");
            f.name(crew, "Night crew");
            helper.assertValueEqual(f.count(), 2, "one line for the priority and one for the name");
            String lines = f.press("review", tag -> { }).detail().getList("lines", Tag.TAG_COMPOUND).toString();
            helper.assertTrue(lines.contains("Crew") && lines.contains("Night crew") && !lines.contains("\"Night\""),
                "told from what it was to what it becomes: " + lines);
            // What goes with a deleted group is told by its deletion alone.
            ResidentGroups.assign(f.colony, Set.of(f.resident), Optional.of(crew));
            f.press("delete", tag -> tag.putUUID("group", crew));
            helper.assertValueEqual(f.count(), 1, "a deletion stands for all that goes with it");
            f.press("discard", tag -> { });
            helper.assertTrue(f.count() == 0 && ResidentGroups.read(f.view()).groups().containsKey(crew),
                "discarded, the pages show the colony again");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void savedOnTopOfWhatOthersChanged(GameTestHelper helper) {
        try (var f = new Book(helper)) {
            UUID crew = ResidentGroups.create(f.colony, "Crew", Optional.empty(), Optional.empty()).orElseThrow();
            UUID gone = ResidentGroups.create(f.colony, "Gone", Optional.empty(), Optional.empty()).orElseThrow();
            f.name(crew, "Night");
            f.engage(crew, Optional.of(false));
            f.engage(gone, Optional.of(false));
            f.assign(GroupScope.RESIDENT, f.resident, Optional.of(gone));
            // Somebody else, meanwhile.
            var icon = Optional.of(ResourceLocation.withDefaultNamespace("wheat"));
            ResidentGroups.edit(f.colony, crew, "Crew", icon, Optional.empty());
            ResidentGroups.delete(f.colony, gone);
            UUID added = ResidentGroups.create(f.colony, "Added", Optional.empty(), Optional.empty()).orElseThrow();
            helper.assertTrue(ResidentGroups.read(f.view()).groups().keySet().equals(Set.of(crew, added)),
                "the draft follows the colony");
            helper.assertValueEqual(f.count(), 4, "the two that can no longer be made still count");
            var review = f.press("review", tag -> { }).detail();
            helper.assertValueEqual(review.getList("skipped", Tag.TAG_COMPOUND).size(), 2, "told before saving");
            var saved = f.press("save", tag -> { }).detail();
            helper.assertValueEqual(saved.getList("skipped", Tag.TAG_COMPOUND).size(), 2, "and told when saved");
            var group = ResidentGroups.read(f.colony).groups().get(crew);
            helper.assertTrue(group.name().equals("Night") && group.icon().equals(icon),
                "a new name leaves the icon another keeper chose");
            helper.assertTrue(!ResidentSettings.read(f.colony).engage(crew).value()
                && ResidentGroups.read(f.colony).groupOf(f.resident).isEmpty(), "the rest is saved without them");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aResidentsOwnRulesWaitToo(GameTestHelper helper) {
        try (var f = new Book(helper)) {
            var server = helper.getLevel().getServer();
            Vocation vocation = f.vocation;
            WorkLevel now = WorkLevel.of(f.body);
            boolean allowed = now.allowed(vocation);
            f.work(f.resident, "toggle", 0);
            WorkLevel drafted = WorkLevel.of(f.view(), server, f.resident).orElseThrow();
            helper.assertTrue(drafted.allowed(vocation) != allowed && now.allowed(vocation) == allowed
                && now.own(vocation).follows(), "the resident goes on as before");
            f.press("save", tag -> { });
            helper.assertTrue(now.allowed(vocation) != allowed, "until it is saved");
            f.work(f.resident, "follow", 0);
            f.press("save", tag -> { });
            helper.assertValueEqual(now.own(vocation), WorkRule.FOLLOW, "following again");
            ResidentSettings.edit(f.colony, GroupTree.COLONY, level -> level.work(vocation.id(),
                WorkRule.FOLLOW.allow(!allowed)));
            helper.assertTrue(WorkLevel.of(f.view(), server, f.resident).orElseThrow().allowed(vocation) != allowed,
                "a draft's resident follows the levels above it");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void refusedAsAnythingElseIs(GameTestHelper helper) {
        try (var f = new Book(helper)) {
            UUID crew = ResidentGroups.create(f.colony, "Crew", Optional.empty(), Optional.empty()).orElseThrow();
            helper.assertFalse(f.send(GroupScope.RESIDENT, "setting", tag -> {
                tag.putUUID("scope", crew);
                tag.putString("key", "equipment");
                CompoundTag value = new CompoundTag();
                value.putUUID("profile", UUID.randomUUID());
                tag.put("value", value);
            }).ok(), "an unknown profile");
            helper.assertFalse(f.send(GroupScope.RESIDENT, "assign", tag -> {
                tag.putUUID("group", crew);
                ListTag list = new ListTag();
                for (UUID id : List.of(f.resident, UUID.randomUUID())) {
                    CompoundTag one = new CompoundTag();
                    one.putUUID("id", id);
                    list.add(one);
                }
                tag.put("residents", list);
            }).ok(), "one stranger refuses the whole move");
            helper.assertFalse(f.send(GroupScope.FACILITY, "label", tag -> {
                tag.putUUID("facility", f.first);
                tag.putString("name", "Field");
            }).ok(), "a facility's own name has no draft");
            helper.assertFalse(f.send(GroupScope.RESIDENT, "edit", tag -> {
                tag.putUUID("group", crew);
                tag.putString("name", " ");
            }).ok(), "a blank name");
            helper.assertValueEqual(f.count(), 0, "nothing refused is kept");
            f.player.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.empty());
            helper.assertFalse(f.send(GroupScope.RESIDENT, "save", tag -> { }).ok(), "saving needs the colony chosen");
        }
        helper.succeed();
    }

    /** A keeper with their colony's book open: two farms and one resident. */
    private static final class Book implements AutoCloseable {
        private static long request = 1L << 32;
        final GameTestHelper helper;
        final ServerPlayer player;
        final Colony colony;
        final UUID resident;
        final Body body;
        final UUID first;
        final Vocation vocation;

        Book(GameTestHelper helper) {
            this.helper = helper;
            var level = helper.getLevel();
            player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "draft_keeper"));
            colony = Charters.found(player, "Draft");
            player.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.of(colony.id()));
            var person = PersonBody.RESIDENT.get().create(level);
            person.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO)));
            level.addFreshEntity(person);
            colony.hold(PersonBody.ID, Claimed.Entity.of(person)).orElseThrow();
            resident = person.getUUID();
            body = Bodies.of(person).orElseThrow();
            first = ColonyFront.of(colony).addZone(level,
                ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "farm"),
                Set.of(helper.absolutePos(BlockPos.ZERO)), ColonySettings.empty()).orElseThrow().id();
            vocation = Vocations.all().stream().filter(one -> WorkLevel.of(body).takes(one)
                && WorkLevel.of(body).own(one).follows()).findFirst().orElseThrow();
            helper.assertTrue(FacilityGroups.assignable(colony, first), "a farm has an access list");
        }

        Colony view() {
            return SettingsDraft.view(player, colony);
        }

        int count() {
            return SettingsDraft.status(player, Optional.of(colony)).getInt("count");
        }

        GroupReply send(GroupScope scope, String op, Consumer<CompoundTag> filled) {
            CompoundTag tag = new CompoundTag();
            tag.putString("op", op);
            filled.accept(tag);
            return GroupPressFixture.press(player, new GroupPress(++request, colony.id(), scope, true, tag));
        }

        GroupReply press(GroupScope scope, String op, Consumer<CompoundTag> filled) {
            GroupReply reply = send(scope, op, filled);
            helper.assertTrue(reply.ok(), op + " taken");
            return reply;
        }

        GroupReply press(String op, Consumer<CompoundTag> filled) {
            return press(GroupScope.RESIDENT, op, filled);
        }

        void assign(GroupScope scope, UUID member, Optional<UUID> group) {
            press(scope, "assign", tag -> {
                CompoundTag one = new CompoundTag();
                one.putUUID("id", member);
                ListTag list = new ListTag();
                list.add(one);
                tag.put(scope.members(), list);
                group.ifPresent(id -> tag.putUUID("group", id));
            });
        }

        void engage(UUID scope, Optional<Boolean> fight) {
            press("setting", tag -> {
                tag.putUUID("scope", scope);
                tag.putString("key", "engage");
                fight.ifPresent(on -> {
                    CompoundTag value = new CompoundTag();
                    value.putBoolean("engage", on);
                    tag.put("value", value);
                });
            });
        }

        void work(UUID scope, String act, int notches) {
            press("work", tag -> {
                tag.putUUID("scope", scope);
                tag.putString("act", act);
                tag.putInt("notches", notches);
                ListTag vocations = new ListTag();
                vocations.add(StringTag.valueOf(vocation.id().toString()));
                tag.put("vocations", vocations);
            });
        }

        void name(UUID group, String name) {
            press("edit", tag -> {
                tag.putUUID("group", group);
                tag.putString("name", name);
            });
        }

        @Override
        public void close() {
            ColonyFront.forget(colony.id());
            colony.raze();
            body.mob().discard();
        }
    }
}
