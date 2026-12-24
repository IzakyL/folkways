package io.github.izakyl.folkways.core.plan.internal;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateDraft;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Groups, settings, access lists and labels written the way the assistant writes them. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AccessStateGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(AccessStateGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void listsLimitBothSidesLevelByLevel(GameTestHelper helper) {
        try (var f = new FacilityGroupGameTests.Farms(helper)) {
            var state = new State(f);
            state.write("facility_groups/Farms", "{members: ['" + f.second + "']}");
            UUID farms = FacilityGroups.read(f.colony).groupOf(f.second).orElseThrow().id();
            state.write("facility_groups/Inner", "{parent: '" + farms + "', members: ['" + f.first + "']}");
            String own = "residents/" + f.resident + "/facilities";
            helper.assertTrue(state.read(own).isJsonNull(), "a resident follows until it sets a list");
            state.write(own, "{mode: 'only', facility_groups: ['" + farms + "']}");
            helper.assertTrue(f.allows(f.first) && f.allows(f.second), "a listed group takes in its subgroups");
            helper.assertValueEqual(state.read(own),
                json("{mode: 'only', facilities: [], facility_groups: ['" + farms + "']}"), "reads back what is set");
            String lost = state.write("facility_groups/" + farms, "null");
            helper.assertTrue(lost.contains("preview.emptied_residents"), "the confirmation names who loses everything");
            helper.assertTrue(!f.allows(f.first) && !f.allows(f.second), "an emptied list allows nothing");
            helper.assertTrue(state.write(own, "null").contains("preview.no_facilities"), "says what it was");
            helper.assertTrue(f.allows(f.first), "following an open colony lifts the limit");

            String colony = state.write("colony/facilities", "{mode: 'only', facilities: ['" + f.first + "']}");
            helper.assertTrue(colony.contains("preview.colony") && colony.contains("preview.only"), "names the colony");
            helper.assertTrue(f.allows(f.first) && !f.allows(f.second), "the colony's list holds for those that follow");
            var effective = state.read("residents/" + f.resident + "/effective").getAsJsonObject()
                .getAsJsonObject("facilities");
            helper.assertValueEqual(effective.get("from").getAsString(), "colony", "the source is told");
            helper.assertTrue(state.write(own, "{mode: 'all'}").contains("preview.all_facilities"), "says it is open");
            helper.assertTrue(f.allows(f.second), "a nearer level replaces the list");
            String kept = "{mode: 'all', facilities: ['" + f.first + "'], facility_groups: []}";
            helper.assertTrue(state.write(own, kept).contains("preview.all_facilities.kept") && f.allows(f.second),
                "a list can be kept while it is off");
            helper.assertValueEqual(state.read(own), json(kept), "reads back the list that is off");

            state.write("resident_groups/Crew", "{members: ['" + f.resident + "']}");
            UUID crew = ResidentGroups.read(f.colony).groupOf(f.resident).orElseThrow().id();
            String operators = "facilities/" + f.first + "/operators";
            helper.assertTrue(state.write(operators, "{mode: 'only', resident_groups: ['" + crew + "']}")
                .contains("Crew"), "the confirmation names the listed group");
            helper.assertTrue(f.allows(f.first)
                && !Operators.read(f.colony).admits(f.first, UUID.randomUUID()), "only the group may use it");
            helper.assertTrue(state.write(operators, "{mode: 'only'}").contains("preview.no_residents"), "nobody");
            helper.assertFalse(f.allows(f.first), "an empty list lets nobody in");
            state.write(operators, "null");
            helper.assertTrue(f.allows(f.first), "with nothing over it, a facility is open again");
            helper.assertTrue(state.read("facilities/" + f.first + "/effective").getAsJsonObject()
                .getAsJsonObject("operators").get("from").isJsonNull(), "what no level sets comes from none");
            refused(helper, state, "colony/operators", "{mode: 'only'}");

            for (String value : new String[] {"{mode: 'only', facilities: ['" + UUID.randomUUID() + "']}",
                    "{mode: 'only', facility_groups: ['" + UUID.randomUUID() + "']}", "{mode: 'some'}", "[]",
                    "{facilities: []}", "{mode: 'only', residents: []}"}) {
                refused(helper, state, own, value);
            }
            refused(helper, state, "residents/" + UUID.randomUUID() + "/facilities", "{mode: 'all'}");
            refused(helper, state, "residents/" + crew + "/facilities", "{mode: 'all'}");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void settingsFollowTheLevelAbove(GameTestHelper helper) {
        try (var f = new FacilityGroupGameTests.Farms(helper)) {
            var state = new State(f);
            state.write("resident_groups/Crew", "{members: ['" + f.resident + "']}");
            UUID crew = ResidentGroups.read(f.colony).groupOf(f.resident).orElseThrow().id();
            String group = "resident_groups/" + crew + "/";
            String own = "residents/" + f.resident + "/";
            state.write("colony/hours", "'0-12000'");
            state.write("colony/engage", "false");
            state.write(group + "hours", "'flexible'");
            var settings = ResidentSettings.read(f.colony);
            helper.assertValueEqual(settings.hours(f.resident).value(), WorkingHours.FLEXIBLE, "the group's hours");
            helper.assertFalse(settings.engage(f.resident).value(), "the colony's answer to threats");
            helper.assertTrue(state.read(own + "hours").isJsonNull(), "the resident sets nothing itself");
            var effective = state.read(own + "effective").getAsJsonObject();
            helper.assertValueEqual(effective.getAsJsonObject("hours"),
                json("{value: 'flexible', from: 'resident_groups/" + crew + "'}").getAsJsonObject(), "told with its level");
            helper.assertTrue(state.write(group + "hours", "null").contains("preview.follow"), "says what it follows");
            helper.assertValueEqual(ResidentSettings.read(f.colony).hours(f.resident).value(),
                WorkingHours.parse("0-12000"), "then the colony's");

            UUID profile = EquipmentProfiles.of(f.colony).create("Guards").id();
            helper.assertTrue(state.write(group + "equipment", "'" + profile + "'").contains("Guards"), "names the profile");
            helper.assertTrue(ResidentSettings.read(f.colony).equipment(f.resident).value().equals(Optional.of(profile)),
                "the group's profile");
            state.write(own + "equipment", "'none'");
            helper.assertTrue(ResidentSettings.read(f.colony).equipment(f.resident).value().isEmpty()
                && state.read(own + "equipment").equals(json("'none'")), "none differs from following");
            state.write(own + "equipment", "null");
            helper.assertTrue(ResidentSettings.read(f.colony).equipment(f.resident).value().isPresent(), "follows again");

            String vocation = Vocations.ids().getFirst().toString();
            String work = "work/" + StateRegistry.segment(vocation);
            state.write("colony/" + work, "{allowed: false, keenness: 1}");
            state.write(group + work, "{allowed: true}");
            var rule = ResidentSettings.read(f.colony).work(f.resident, Vocations.ids().getFirst());
            helper.assertTrue(rule.allowed().equals(Optional.of(true))
                && rule.priority().equals(Optional.of(Keenness.FIRST)), "each part follows on its own");
            state.write(group + work, "{keenness: 4}");
            helper.assertValueEqual(state.read(group + work), json("{allowed: true, keenness: 4}"), "writes merge");
            state.write(group + work, "{allowed: null}");
            helper.assertValueEqual(state.read(group + work), json("{allowed: null, keenness: 4}"), "None follows");
            state.write(group + work, "null");
            helper.assertTrue(state.read(group + work).isJsonNull(), "deleting the rule follows entirely");

            var before = ResidentSettings.read(f.colony);
            refused(helper, state, "colony/hours", "'inherit'");
            refused(helper, state, "colony/hours", "'1-2'");
            refused(helper, state, "colony/engage", "'yes'");
            refused(helper, state, group + "equipment", "'" + UUID.randomUUID() + "'");
            refused(helper, state, group + work, "{keenness: 9}");
            refused(helper, state, "resident_groups/" + UUID.randomUUID() + "/engage", "true");
            refused(helper, state, "resident_groups/" + f.resident + "/engage", "true");
            refused(helper, state, "resident_groups/" + f.resident + "/" + work, "{keenness: 1}");
            helper.assertTrue(before == ResidentSettings.read(f.colony), "refusals change nothing");

            state.write(group + "engage", "true");
            helper.assertTrue(state.write("resident_groups/" + crew, "null").contains("preview.group_settings_lost"),
                "deleting a group says its settings go");
            helper.assertFalse(ResidentSettings.read(f.colony).engage(f.resident).value(), "back to the colony's");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void groupsMergeMoveAndRefuse(GameTestHelper helper) {
        try (var f = new FacilityGroupGameTests.Farms(helper)) {
            var state = new State(f);
            state.write("facility_groups/East", "{icon: 'minecraft:wheat', members: ['" + f.first + "', '"
                + f.second + "']}");
            UUID east = FacilityGroups.read(f.colony).groupOf(f.first).orElseThrow().id();
            state.write("facility_groups/West", "{parent: '" + east + "', members: ['" + f.second + "']}");
            UUID west = FacilityGroups.read(f.colony).groupOf(f.second).orElseThrow().id();
            helper.assertTrue(!west.equals(east), "a member moves out of its previous group");
            state.write("facility_groups/" + east, "{name: 'Fields'}");
            var renamed = FacilityGroups.read(f.colony).groups().get(east);
            helper.assertTrue(renamed.name().equals("Fields") && renamed.icon().isPresent()
                && renamed.members().equals(Set.of(f.first)), "fields left out are kept");
            state.write("facility_groups/" + west, "{parent: null, members: []}");
            var emptied = FacilityGroups.read(f.colony).groups().get(west);
            helper.assertTrue(emptied.parent().isEmpty() && emptied.members().isEmpty(), "None and [] clear");

            var before = FacilityGroups.read(f.colony);
            refused(helper, state, "facility_groups/" + east, "{parent: '" + east + "'}");
            refused(helper, state, "facility_groups/" + east, "{members: ['" + UUID.randomUUID() + "']}");
            refused(helper, state, "facility_groups/" + east, "{path: 'x'}");
            helper.assertTrue(before == FacilityGroups.read(f.colony), "refusals change nothing");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void labelsSetAndReset(GameTestHelper helper) {
        try (var f = new FacilityGroupGameTests.Farms(helper)) {
            var state = new State(f);
            String path = "facilities/" + f.first + "/label";
            var plain = Operations.find(f.colony, f.first).orElseThrow().shownTitle(f.colony);
            state.write(path, "{name: 'North field', icon: 'minecraft:wheat'}");
            helper.assertValueEqual(Operations.find(f.colony, f.first).orElseThrow().shownTitle(f.colony).getString(),
                "North field", "named");
            state.write(path, "null");
            helper.assertValueEqual(Operations.find(f.colony, f.first).orElseThrow().shownTitle(f.colony), plain,
                "deleting the label restores the default");
        }
        helper.succeed();
    }

    private static void refused(GameTestHelper helper, State state, String path, String value) {
        try {
            state.write(path, value);
        } catch (OperationRegistry.Refused expected) {
            return;
        }
        helper.fail(path + " accepted " + value);
    }

    private static JsonElement json(String value) {
        return JsonParser.parseString(value);
    }

    private record State(StateContext context) {
        State(FacilityGroupGameTests.Farms f) {
            this(new StateContext(f.colony, new Actor.Building(UUID.randomUUID()), Scope.COLONY));
        }

        private StateDraft draft() {
            return new StateDraft(StateRegistry.STATES, StateRegistry.STATES.snapshot(context, false));
        }

        JsonElement read(String path) {
            return draft().read(path, steps -> { }).value();
        }

        /** Applies the change and tells what the player would have confirmed. */
        String write(String path, String text) {
            JsonElement value = json(text);
            var draft = draft();
            draft.write(path, value.equals(JsonNull.INSTANCE), () -> value, steps -> { }, () -> { });
            var summaries = new StringBuilder();
            for (var change : draft.changes()) {
                var operation = StateRegistry.STATES.operation(context, change.path(), change.after());
                var plan = StateRegistry.STATES.operations().prepare(context, operation.name(), operation.arguments());
                summaries.append(plan.summary());
                JsonObject reply = plan.apply().get().join().data();
                if (reply.has("error")) {
                    throw new IllegalStateException(reply.toString());
                }
            }
            return summaries.toString();
        }
    }
}
