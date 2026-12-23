package io.github.izakyl.folkways.core.resident.internal;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.effect.perk.GlobalPerks;
import io.github.izakyl.folkways.core.effect.perk.PerkLibrary;
import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.effect.perk.Perks;
import io.github.izakyl.folkways.core.build.BuildContent;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.core.testing.Purity;
import java.util.Map;
import net.minecraft.core.BlockPos;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PerkGrowthGameTests {
    @SubscribeEvent public static void register(RegisterGameTestsEvent event) { event.register(PerkGrowthGameTests.class); }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void derivedPerksReuseEffectsUntilExperienceLoadOrGrantsChange(GameTestHelper helper) {
        BodyPerks perks = new BodyPerks();
        perks.addXp(FarmingContent.VOCATION, 180, RandomSource.create(7));
        var effects = perks.effects();
        helper.assertTrue(perks.effects() == effects, "unchanged ranks reuse derived effects");
        perks.addXp(FarmingContent.VOCATION, 300, RandomSource.create(7));
        helper.assertTrue(perks.effects() != effects, "experience invalidates derived effects");
        effects = perks.effects();
        perks.load(perks.save());
        helper.assertTrue(perks.effects() != effects, "loading invalidates derived effects");
        effects = perks.effects();
        PerkPool.regrant();
        helper.assertTrue(perks.effects() != effects, "grant changes invalidate derived effects");
        var kind = new ResidentKind(PersonBody.ID, new ResidentKind.Growth.Built(Map.of(GlobalPerks.BRISK, 1)),
            PersonBody.person().locomotion());
        var fixed = new BodyState().perks(kind);
        helper.assertTrue(new BodyState().perks(kind) == fixed, "built bodies reuse fixed perks");
        var granted = fixed.effects();
        PerkPool.regrant();
        helper.assertTrue(fixed.effects() != granted, "built-body effects follow the grant version");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void bodyReadsLeaveAbsentAttachmentsAndTracksAbsent(GameTestHelper helper) {
        var person = PersonBody.RESIDENT.get().create(helper.getLevel());
        person.setPos(helper.absolutePos(new BlockPos(1, 1, 1)).getCenter());
        helper.getLevel().addFreshEntity(person);
        person.removeData(FolkwaysAttachments.BODY_STATE);
        person.removeData(FolkwaysAttachments.LICENCES);
        try {
            var pack = person.pack();
            var licences = person.licences();
            Purity.assertPure(helper, "absent body attachments", () -> {
                person.pack().contents();
                person.licences().revision();
                person.colonyId();
                person.doing();
                person.balk();
                person.effects();
                for (var vocation : Vocations.all()) {
                    person.perks().level(vocation.id());
                    person.perks().xp(vocation.id());
                    person.perks().nextLevelXp(vocation.id());
                    person.perks().ranks(vocation.id());
                    licences.of(vocation);
                }
            });
            helper.assertTrue(!person.hasData(FolkwaysAttachments.BODY_STATE)
                    && !person.hasData(FolkwaysAttachments.LICENCES),
                "reads must not create attachments");
            pack.setItem(0, Items.BREAD.getDefaultInstance());
            helper.assertTrue(person.hasData(FolkwaysAttachments.BODY_STATE),
                "explicit inventory write attaches state");
            helper.assertValueEqual(person.pack().count(Items.BREAD), 1, "write through the empty pack persists");
            var trade = licences.trade(Vocations.all().iterator().next()).orElseThrow();
            licences.allow(trade, false);
            helper.assertTrue(person.hasData(FolkwaysAttachments.LICENCES), "explicit licence write attaches state");
            var before = person.getData(FolkwaysAttachments.BODY_STATE)
                .serializeNBT(helper.getLevel().registryAccess());
            Purity.assertPure(helper, "existing body tracks", () -> {
                for (var vocation : Vocations.all()) {
                    person.perks().level(vocation.id());
                    person.perks().xp(vocation.id());
                    person.perks().ranks(vocation.id());
                }
            });
            helper.assertValueEqual(person.getData(FolkwaysAttachments.BODY_STATE)
                .serializeNBT(helper.getLevel().registryAccess()), before,
                "vocation queries do not insert tracks");
        } finally {
            person.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void malformedTracksFailInsteadOfRepairingProgressOrRanks(GameTestHelper helper) {
        BodyPerks grown = new BodyPerks();
        grown.addXp(FarmingContent.VOCATION, BodyPerks.xpForLevel(3), RandomSource.create(9));
        List<Consumer<CompoundTag>> corruptions = List.of(
            tag -> tag.getCompound("global").putInt("xp", -1),
            tag -> tag.getCompound("global").putInt("labor_remainder", -1),
            tag -> tag.getCompound("global").putInt("labor_remainder", 20),
            tag -> tag.getCompound("vocations").putString(FarmingContent.VOCATION.toString(), "bad track"),
            tag -> {
                var owned = tag.getCompound("global").getList("owned", Tag.TAG_COMPOUND);
                owned.add(owned.getCompound(0).copy());
            },
            tag -> farmTrack(tag).getList("owned", Tag.TAG_COMPOUND).getCompound(0)
                .putString("id", GlobalPerks.BRISK),
            tag -> farmTrack(tag).getList("owned", Tag.TAG_COMPOUND).getCompound(0)
                .putString("id", BuildContent.QUICK_HANDS),
            tag -> tag.getCompound("global").getList("owned", Tag.TAG_COMPOUND).getCompound(0)
                .putString("id", FarmingContent.QUICK_HANDS));
        for (Consumer<CompoundTag> corrupt : corruptions) {
            CompoundTag saved = grown.save();
            corrupt.accept(saved);
            boolean rejected = false;
            try {
                new BodyPerks().load(saved);
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            helper.assertTrue(rejected, "malformed perk tracks must fail loading");
        }
        CompoundTag saved = grown.save();
        var owned = farmTrack(saved).getList("owned", Tag.TAG_COMPOUND);
        owned.getCompound(0).putInt("rank", Integer.MAX_VALUE);
        String known = owned.getCompound(0).getString("id");
        CompoundTag unknown = owned.getCompound(0).copy();
        unknown.putString("id", "missing_plugin_perk");
        owned.add(unknown);
        BodyPerks restored = new BodyPerks();
        restored.load(saved);
        helper.assertValueEqual(restored.rank(known), PerkPool.maxRank(known), "dynamic rank cap still applies");
        helper.assertValueEqual(restored.rank("missing_plugin_perk"), 0, "unknown perks are still skipped");
        helper.succeed();
    }

    private static CompoundTag farmTrack(CompoundTag tag) {
        return tag.getCompound("vocations").getCompound(FarmingContent.VOCATION.toString());
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void tracksExposeExperienceAndKeepSharedRanksSeparate(GameTestHelper helper) {
        BodyPerks grown = new BodyPerks();
        RandomSource random = RandomSource.create(29);
        grown.addXp(FarmingContent.VOCATION, 1120, random);
        grown.addXp(BuildContent.VOCATION, 200, random);
        BodyPerks restored = new BodyPerks(); restored.load(grown.save());
        Perks perks = restored;
        helper.assertValueEqual(perks.xp(FarmingContent.VOCATION), 1120, "cumulative trade experience survives reload");
        helper.assertValueEqual(perks.nextLevelXp(FarmingContent.VOCATION), 1500, "next level's cumulative threshold");
        helper.assertValueEqual(perks.maxLevel(FarmingContent.VOCATION), 10, "level cap is independent of pool depth");
        helper.assertValueEqual(perks.ranks(FarmingContent.VOCATION).values().stream().mapToInt(Integer::intValue).sum(), 3, "farm draws only");
        helper.assertValueEqual(perks.ranks(BuildContent.VOCATION).values().stream().mapToInt(Integer::intValue).sum(), 1, "building draws only");
        helper.assertValueEqual(perks.globalRanks().values().stream().mapToInt(Integer::intValue).sum(), 2,
            "global and library shared milestones");
        helper.assertFalse(perks.ranks(FarmingContent.VOCATION).keySet().stream().anyMatch(PerkPool::global), "no shared ranks in trade");
        Map<String, Integer> snapshot = perks.ranks(FarmingContent.VOCATION);
        restored.addXp(FarmingContent.VOCATION, BodyPerks.xpForLevel(10), random);
        helper.assertValueEqual(snapshot.values().stream().mapToInt(Integer::intValue).sum(), 3, "exposure is a snapshot");
        helper.assertValueEqual(perks.nextLevelXp(FarmingContent.VOCATION), 0, "capped trade has no next level");
        Perks fixed = Perks.fixed(Map.of(FarmingContent.QUICK_HANDS, 2, BuildContent.QUICK_HANDS, 1,
            GlobalPerks.BRISK, 3, PerkLibrary.NIGHT_OWL, 1));
        helper.assertValueEqual(fixed.ranks(FarmingContent.VOCATION), Map.of(FarmingContent.QUICK_HANDS, 2), "fixed farm ranks follow their pool");
        helper.assertValueEqual(fixed.globalRanks(), Map.of(GlobalPerks.BRISK, 3, PerkLibrary.NIGHT_OWL, 1),
            "fixed shared ranks include the library");
        helper.assertTrue(fixed.xp(FarmingContent.VOCATION) == 0 && fixed.nextLevelXp(FarmingContent.VOCATION) == 0
            && fixed.maxLevel(FarmingContent.VOCATION) == 0, "fixed ranks do not grow");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void tenOccupationalDrawsAndThreeSharedMilestones(GameTestHelper helper) {
        BodyPerks perks = new BodyPerks();
        perks.addXp(FarmingContent.VOCATION, BodyPerks.xpForLevel(10), RandomSource.create(17));
        helper.assertValueEqual(perks.level(FarmingContent.VOCATION), 10, "ten levels");
        helper.assertValueEqual(perks.ranks().entrySet().stream().filter(entry -> !PerkPool.global(entry.getKey()))
            .mapToInt(Map.Entry::getValue).sum(), 10, "ten occupational ranks");
        helper.assertValueEqual(perks.ranks().entrySet().stream().filter(entry -> PerkPool.global(entry.getKey()))
            .mapToInt(Map.Entry::getValue).sum(), 6, "three shared and three library draws at three, six and ten");
        helper.assertValueEqual(perks.rank(BuildContent.QUICK_HANDS), 0, "another occupation never appears");
        perks.ranks().forEach((id, rank) -> helper.assertTrue(rank >= 1 && rank <= PerkPool.maxRank(id), "bounded rank " + id));
        helper.assertFalse(PerkPool.vocationCandidates(FarmingContent.VOCATION, Map.of(FarmingContent.QUICK_HANDS, 3))
            .contains(FarmingContent.QUICK_HANDS), "max rank leaves the pool");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void everyResidentDiscoversThreeSpecialitiesByLevelFive(GameTestHelper helper) {
        for (int seed = 0; seed < 100; seed++) {
            BodyPerks perks = new BodyPerks();
            perks.addXp(FarmingContent.VOCATION, BodyPerks.xpForLevel(5), RandomSource.create(seed));
            long known = perks.ranks().keySet().stream().filter(id -> !PerkPool.global(id)).count();
            helper.assertTrue(known >= 3, "three specialities, seed " + seed);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void shortJobsAccumulateLaborSecondsAcrossSaveAndLoad(GameTestHelper helper) {
        BodyPerks perks = new BodyPerks();
        RandomSource random = RandomSource.create(1);
        perks.worked(BuildContent.VOCATION, 3599, random);
        helper.assertValueEqual(perks.level(BuildContent.VOCATION), 0, "three minutes needed for first draw");
        BodyPerks restored = new BodyPerks(); restored.load(perks.save());
        restored.worked(BuildContent.VOCATION, 1, random);
        helper.assertValueEqual(restored.level(BuildContent.VOCATION), 1, "fractional second survives save");
        helper.assertValueEqual(restored.ranks().values().stream().mapToInt(Integer::intValue).sum(), 1, "exactly one draw");
        restored.addXp(BuildContent.VOCATION, -1000, random);
        helper.assertValueEqual(restored.level(BuildContent.VOCATION), 1, "negative rewards cannot remove growth");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void sharedMilestonesSurviveReloadAndCarryBetweenTrades(GameTestHelper helper) {
        BodyPerks perks = new BodyPerks();
        RandomSource random = RandomSource.create(31);
        perks.addXp(FarmingContent.VOCATION, BodyPerks.xpForLevel(3), random);
        BodyPerks restored = new BodyPerks(); restored.load(perks.save());
        restored.addXp(FarmingContent.VOCATION, 1, random);
        helper.assertValueEqual(restored.ranks().values().stream().mapToInt(Integer::intValue).sum(), 5,
            "reload does not repeat milestone");
        restored.addXp(BuildContent.VOCATION, BodyPerks.xpForLevel(3), random);
        helper.assertValueEqual(restored.ranks().values().stream().mapToInt(Integer::intValue).sum(), 10,
            "each trade earns its own shared milestone");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void currentTracksPreserveLevelsXpAndGlobalRanks(GameTestHelper helper) {
        BodyPerks perks = new BodyPerks();
        perks.addXp(FarmingContent.VOCATION, BodyPerks.xpForLevel(3), RandomSource.create(9));
        CompoundTag saved = perks.save();
        BodyPerks restored = new BodyPerks();
        restored.load(saved);
        helper.assertValueEqual(restored.level(FarmingContent.VOCATION), perks.level(FarmingContent.VOCATION),
            "vocation level survives reload");
        CompoundTag loaded = restored.save();
        helper.assertValueEqual(loaded.getCompound("vocations").getCompound(FarmingContent.VOCATION.toString()),
            saved.getCompound("vocations").getCompound(FarmingContent.VOCATION.toString()),
            "vocation XP and ranks survive reload");
        helper.assertValueEqual(loaded.getCompound("global"), saved.getCompound("global"),
            "global track survives reload");
        helper.assertValueEqual(loaded.getCompound("library"), saved.getCompound("library"),
            "library track survives reload");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void perkLibraryIsDrawnApartAndGrantsItsFourHabits(GameTestHelper helper) {
        helper.assertTrue(PerkPool.library(PerkLibrary.TIRELESS) && PerkPool.library(PerkLibrary.NIGHT_OWL)
            && PerkPool.library(PerkLibrary.EARLY_BIRD) && PerkPool.library(PerkLibrary.VIGOROUS),
            "the four words belong to the library");
        List<String> words = PerkPool.libraryCandidates(Map.of());
        helper.assertTrue(words.containsAll(List.of(PerkLibrary.TIRELESS, PerkLibrary.NIGHT_OWL,
            PerkLibrary.EARLY_BIRD, PerkLibrary.VIGOROUS)), "library candidates come from the library");
        helper.assertFalse(PerkPool.globalCandidates(Map.of()).stream().anyMatch(PerkPool::library),
            "the global pool does not draw library words");
        List<String> hauling = PerkPool.vocationCandidates(Vocations.HAULING, Map.of());
        helper.assertFalse(hauling.contains(PerkLibrary.NIGHT_OWL) || hauling.contains("hauling_endurance"),
            "library words and the removed hauling perk never appear in a trade pool");
        for (int rank = 1; rank <= 3; rank++) {
            var effects = PerkPool.effects(Map.of(PerkLibrary.TIRELESS, rank));
            double expected = rank == 1 ? 1.25 : rank == 2 ? 1.50 : 2.00;
            helper.assertTrue(Math.abs(effects.value(Stats.REST_RATE) - expected) < 1e-9,
                "rested recovery rank " + rank);
            helper.assertTrue(effects.value(Stats.FATIGUE) == 1.0, "tireless no longer lightens fatigue");
        }
        helper.assertTrue(PerkPool.effects(Map.of(PerkLibrary.NIGHT_OWL, 1)).has(Stats.NIGHT_OWL), "night owl flag");
        helper.assertTrue(PerkPool.effects(Map.of(PerkLibrary.EARLY_BIRD, 1)).has(Stats.EARLY_BIRD), "early bird flag");
        helper.assertTrue(PerkPool.effects(Map.of(PerkLibrary.VIGOROUS, 1)).has(Stats.VIGOROUS), "vigorous flag");
        helper.assertFalse(PerkPool.effects(Map.of(PerkLibrary.NIGHT_OWL, 1)).has(Stats.EARLY_BIRD),
            "day and night habits stay separate");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void libraryDrawsFollowMilestonesAndStopAtSix(GameTestHelper helper) {
        BodyPerks perks = new BodyPerks();
        RandomSource random = RandomSource.create(41);
        perks.addXp(FarmingContent.VOCATION, BodyPerks.xpForLevel(10), random);
        helper.assertValueEqual(libraryRanks(perks), 3, "three milestones draw three library ranks");
        perks.addXp(BuildContent.VOCATION, BodyPerks.xpForLevel(10), random);
        helper.assertValueEqual(libraryRanks(perks), 6, "two trades fill the six-rank library");
        helper.assertTrue(PerkPool.libraryCandidates(perks.globalRanks()).isEmpty(),
            "a full library leaves no candidates");
        var third = Vocations.ids().stream()
            .filter(id -> !id.equals(FarmingContent.VOCATION) && !id.equals(BuildContent.VOCATION))
            .findFirst().orElseThrow();
        perks.addXp(third, BodyPerks.xpForLevel(10), random);
        helper.assertValueEqual(libraryRanks(perks), 6, "a full library draws no more");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void oldLibraryWordsAndRemovedHaulingWordLoadWithoutBreakingSaves(GameTestHelper helper) {
        BodyPerks grown = new BodyPerks();
        grown.addXp(FarmingContent.VOCATION, BodyPerks.xpForLevel(3), RandomSource.create(13));
        CompoundTag saved = grown.save();
        saved.remove("library");
        CompoundTag global = saved.getCompound("global");
        var owned = global.getList("owned", Tag.TAG_COMPOUND);
        owned.clear();
        var tireless = new CompoundTag();
        tireless.putString("id", PerkLibrary.TIRELESS);
        tireless.putInt("rank", 2);
        owned.add(tireless);
        var endurance = new CompoundTag();
        endurance.putString("id", "hauling_endurance");
        endurance.putInt("rank", 3);
        owned.add(endurance);
        BodyPerks restored = new BodyPerks();
        restored.load(saved);
        helper.assertValueEqual(restored.rank(PerkLibrary.TIRELESS), 2, "an old global library word keeps its rank");
        helper.assertValueEqual(restored.rank("hauling_endurance"), 0, "a removed hauling word is skipped");
        CompoundTag resaved = restored.save();
        helper.assertTrue(resaved.getCompound("library").getList("owned", Tag.TAG_COMPOUND).size() == 1,
            "the library word moves into the library track");
        helper.assertFalse(resaved.getCompound("global").getList("owned", Tag.TAG_COMPOUND).toString()
            .contains(PerkLibrary.TIRELESS), "the global track no longer keeps it");
        helper.assertTrue(Math.abs(restored.effects().value(Stats.REST_RATE) - 1.50) < 1e-9,
            "the migrated word still grants its effect");
        helper.succeed();
    }

    private static int libraryRanks(BodyPerks perks) {
        return perks.globalRanks().entrySet().stream().filter(entry -> PerkPool.library(entry.getKey()))
            .mapToInt(Map.Entry::getValue).sum();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void occupationalSpeedDoesNotBundleUnrelatedAbilities(GameTestHelper helper) {
        helper.assertFalse(PerkPool.effects(Map.of(FarmingContent.QUICK_HANDS, 3)).has(FarmingContent.REPLANTS),
            "speed and replanting are independent");
        helper.assertTrue(PerkPool.effects(Map.of(BuildContent.QUICK_HANDS, 3)).value(Stats.TOOL_WEAR, BuildContent.VOCATION) == 1.0,
            "construction speed does not grant tool care");
        helper.assertTrue(PerkPool.effects(Map.of(GlobalPerks.LONGARM, 3)).value(Stats.REACH) == 1.5,
            "longarm has substantial reach");
        helper.assertFalse(PerkPool.globalCandidates(Map.of()).contains(GlobalPerks.GOLEM_PACK_ROOM),
            "fixed golem capacity is not drawn");
        helper.succeed();
    }
}
