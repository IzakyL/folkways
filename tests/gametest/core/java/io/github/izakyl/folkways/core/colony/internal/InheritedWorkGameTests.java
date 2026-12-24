package io.github.izakyl.folkways.core.colony.internal;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.resident.api.Licences;
import io.github.izakyl.folkways.core.resident.api.Locomotions;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.resident.internal.ResidentLicences;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class InheritedWorkGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(InheritedWorkGameTests.class);
    }

    private static final ResourceLocation FIRST = Vocations.HAULING;
    private static final ResourceLocation SECOND = ResourceLocation.fromNamespaceAndPath("folkways_core", "building");

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void declare(Declaring event) {
        event.residentKind(ResidentKind.growing(id("optional_work"), Locomotions.named(Locomotions.WALKING))
            .taking(Map.of(Stake.vocation(FIRST), Participation.OPTIONAL, Stake.vocation(SECOND), Participation.OPTIONAL))
            .withWorkDefaults());
        event.residentKind(ResidentKind.growing(id("bound_work"), Locomotions.named(Locomotions.WALKING))
            .taking(Map.of(Stake.vocation(FIRST), Participation.ALWAYS)).withWorkDefaults());
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void invalidSavedPriorityFails(GameTestHelper helper) {
        var provider = helper.getLevel().registryAccess();
        var licences = new ResidentLicences(id("optional_work"));
        licences.setKeenness(trade(licences, FIRST), Keenness.SECOND);
        for (int number : new int[]{-1, 0, 5, Integer.MAX_VALUE}) {
            CompoundTag saved = licences.serializeNBT(provider);
            saved.getCompound("rules").getCompound(FIRST.toString()).putInt("priority", number);
            boolean rejected = false;
            try {
                licences.deserializeNBT(provider, saved);
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            helper.assertTrue(rejected, "an invalid saved priority must fail: " + number);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void colonyWorkKeepsVocationsOfMissingModsThroughEdits(GameTestHelper helper) {
        var data = new ColonyData();
        var colony = data.works();
        var missing = id("missing_plugin/trade");
        var rule = new WorkRule(Optional.of(false), Optional.of(Keenness.SECOND));
        ResidentSettings.edit(colony, GroupTree.COLONY, level -> level.work(missing, rule));
        ResidentSettings.edit(colony, GroupTree.COLONY, level -> level.work(FIRST, WorkRule.FOLLOW.allow(false)));
        ResidentSettings.edit(colony, GroupTree.COLONY, level -> level.work(SECOND, WorkRule.FOLLOW));
        var restored = ColonyData.load(Reader.of(data.save(new CompoundTag()))).orElseThrow().works();
        helper.assertValueEqual(ResidentSettings.read(restored).own(GroupTree.COLONY).work(),
            Map.of(missing, rule, FIRST, WorkRule.FOLLOW.allow(false)),
            "rules round trip, unknown vocations too, and one that sets nothing takes no entry");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void residentsFollowPermissionAndPriorityApart(GameTestHelper helper) {
        var colony = new ColonyData().works();
        var licences = licences("optional_work", colony);
        var first = trade(licences, FIRST);
        helper.assertTrue(licences.allows(first) && licences.keennessOf(first) == Keenness.DEFAULT,
            "with nothing set the vocation's own defaults hold");
        long untouched = licences.revision();
        set(colony, FIRST, new WorkRule(Optional.of(false), Optional.of(Keenness.FIRST)));
        helper.assertTrue(!licences.allows(first) && licences.keennessOf(first) == Keenness.FIRST, "the colony's rule holds");
        helper.assertTrue(licences.revision() != untouched, "a change above has the planner look again");
        licences.allow(first, true);
        helper.assertTrue(licences.allows(first) && licences.keennessOf(first) == Keenness.FIRST,
            "setting permission leaves the priority following");
        set(colony, FIRST, new WorkRule(Optional.of(false), Optional.of(Keenness.FOURTH)));
        helper.assertTrue(licences.allows(first) && licences.keennessOf(first) == Keenness.FOURTH,
            "a later change reaches only what still follows");

        var bound = licences("bound_work", colony);
        helper.assertTrue(bound.allows(trade(bound, FIRST)) && bound.keennessOf(trade(bound, FIRST)) == Keenness.FOURTH,
            "work a kind always does stays allowed and can be ranked");
        set(colony, SECOND, WorkRule.FOLLOW.allow(true));
        helper.assertTrue(bound.trade(Vocations.of(SECOND).orElseThrow()).isEmpty(), "unsupported work gains no licence");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void anOldSaveIsComparedWithTheLevelsAboveOnce(GameTestHelper helper) throws Exception {
        var provider = helper.getLevel().registryAccess();
        var colony = new ColonyData().works();
        set(colony, FIRST, new WorkRule(Optional.of(false), Optional.of(Keenness.FIRST)));
        var licences = licences("optional_work", colony);
        licences.deserializeNBT(provider, TagParser.parseTag("""
            {unsettled:1b,rules:{"%s":{allowed:0b,priority:1},"%s":{priority:2}}}
            """.formatted(FIRST, SECOND)));
        helper.assertTrue(licences.own(trade(licences, FIRST)).follows(), "what matches the colony follows it");
        helper.assertValueEqual(licences.own(trade(licences, SECOND)), WorkRule.FOLLOW.rank(Keenness.SECOND),
            "what differs stays the resident's own");
        helper.assertFalse(licences.serializeNBT(provider).contains("unsettled"), "the save is settled");
        licences.setOwn(trade(licences, FIRST), new WorkRule(Optional.of(false), Optional.of(Keenness.FIRST)));
        helper.assertFalse(licences.own(trade(licences, FIRST)).follows(),
            "a rule set later stays even where it matches the colony");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void optInSurvivesKindCopies(GameTestHelper helper) {
        var kind = ResidentKinds.of(id("optional_work")).orElseThrow();
        helper.assertTrue(kind.embodiedBy(ResidentKind.Embodiment.ITSELF).taking(kind.participations())
            .barehanded(Set.of(FIRST)).workDefaults(), "copy methods keep the opt in");
        helper.succeed();
    }

    private static void set(Colony colony, ResourceLocation vocation, WorkRule rule) {
        ResidentSettings.edit(colony, GroupTree.COLONY, level -> level.work(vocation, rule));
    }

    private static ResidentLicences licences(String kind, Colony colony) {
        UUID resident = UUID.randomUUID();
        return new ResidentLicences(id(kind),
            () -> Optional.of(new ResidentLicences.Above(ResidentSettings.read(colony), resident)), () -> { });
    }

    private static Licences.Trade trade(Licences licences, ResourceLocation vocation) {
        return licences.trade(Vocations.of(vocation).orElseThrow()).orElseThrow();
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("folkways_core", "test/" + name);
    }
}
