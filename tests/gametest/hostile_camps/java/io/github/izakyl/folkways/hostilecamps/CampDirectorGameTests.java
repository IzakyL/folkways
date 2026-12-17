package io.github.izakyl.folkways.hostilecamps;

import com.google.gson.JsonParser;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyGround;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysHostileCampsMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysHostileCampsMod.ID)
@PrefixGameTestTemplate(false)
public final class CampDirectorGameTests {
    private static final ResourceLocation SMALL = id("test/small");
    private static final ResourceLocation HUT = id("camp/spawner_hut");
    private static final ResourceLocation TENT = id("camp/tent");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(CampDirectorGameTests.class);
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void definitionsLoadAndRejectInvalidResources(GameTestHelper helper) {
        var definitions = CampDefinitions.all();
        helper.assertTrue(definitions.containsKey(id("bandit_camp")) && definitions.containsKey(SMALL),
            "reload listener loads built-in and test definitions");
        helper.assertFalse(definitions.containsKey(id("test/unknown")) || definitions.containsKey(id("test/empty")),
            "unknown patterns and empty pools are rejected independently");
        helper.assertTrue(definitions.keySet().stream().toList()
            .equals(definitions.keySet().stream().sorted().toList()),
            "definitions are ordered by id");
        var bandit = definitions.get(id("bandit_camp"));
        var random = RandomSource.create(7);
        helper.assertTrue(bandit.draw(0, random).equals(List.of(HUT))
            && bandit.draw(1, random).equals(List.of(id("camp/bandit_yard"), id("camp/watchtower")))
            && bandit.draw(2, random).equals(List.of(id("camp/bandit_keep"))), "built-in stages match their module counts");
        for (String field : List.of("\"count\":0", "\"count\":1.5", "\"weight\":0", "\"weight\":-1")) {
            String valid = "{\"schemaVersion\":1,\"radius\":{\"min\":10,\"max\":14},"
                + "\"stages\":[{\"draws\":[{\"count\":1,\"pool\":[{\"pattern\":\"folkways_hostile_camps:camp/tent\","
                + "\"weight\":1}]}]}]}";
            String key = field.startsWith("\"count") ? "\"count\":1" : "\"weight\":1";
            boolean rejected = false;
            try {
                CampDefinitions.parse(id("test/numeric"), JsonParser.parseString(valid.replace(key, field))
                    .getAsJsonObject(), helper.getLevel().getServer().getResourceManager());
            } catch (RuntimeException invalid) {
                rejected = true;
            }
            helper.assertTrue(rejected, "illegal numeric value is rejected: " + field);
        }
        helper.succeed();
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void activeColonySpawnsCoreAtLegalDistance(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        fixture.environment.active = false;
        fixture.director.check(1);
        helper.assertTrue(fixture.data.camps.isEmpty(), "an inactive colony does not spawn camps");
        fixture.environment.active = true;
        CampsData.Camp camp = fixture.spawn();
        helper.assertTrue(camp.colony.equals(fixture.colony.id()) && camp.definition.equals(SMALL)
            && camp.dimension.equals(helper.getLevel().dimension()),
            "camp records its target, definition and dimension");
        helper.assertTrue(camp.modules.size() == 1 && camp.modules.getFirst().pattern().equals(HUT)
            && camp.modules.getFirst().origin().equals(camp.core), "the first draw is the core at the camp center");
        double dx = camp.core.getX() - fixture.anchor.getX();
        double dz = camp.core.getZ() - fixture.anchor.getZ();
        helper.assertTrue(dx * dx + dz * dz >= 12 * 12 && dx * dx + dz * dz <= 16 * 16,
            "core origin remains in the configured spawn ring after site search");
        helper.assertTrue(camp.spawners.size() == 1 && camp.chests.size() == 1
            && helper.getLevel().getBlockState(camp.spawners.getFirst()).is(Blocks.SPAWNER),
            "the hut records its spawner and unopened chest");
        fixture.director.check(1);
        helper.assertTrue(fixture.data.camps.size() == 1, "per-colony limit prevents another camp");
        helper.succeed();
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void growthPlacesTwoSeparatedTentsAndPausesWhenInactive(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        CampsData.Camp camp = fixture.spawn();
        fixture.environment.active = false;
        fixture.director.check(100);
        helper.assertTrue(camp.growth == 0 && camp.stage == 0, "inactive colonies gain no growth ticks");
        fixture.environment.active = true;
        fixture.director.check(99);
        helper.assertTrue(camp.stage == 0 && camp.growth == 99, "progress accumulates below the stage threshold");
        fixture.director.check(1);
        helper.assertTrue(camp.stage == 1 && camp.growth == 0, "stage advances exactly at stageTicks");
        fixture.environment.active = false;
        fixture.finishPending(camp);
        helper.assertTrue(camp.modules.size() == 3 && camp.modules.stream()
            .filter(module -> module.pattern().equals(TENT)).count() == 2, "stage one places exactly two tents");
        fixture.assertSpacing(camp);
        helper.succeed();
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void unloadedPendingRetainsFailuresAndResumesPlacement(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        CampsData.Camp camp = fixture.spawn();
        fixture.director.grow(camp);
        fixture.environment.active = false;
        fixture.environment.loaded = false;
        for (int i = 0; i < 12; i++) {
            fixture.director.check(100);
        }
        helper.assertTrue(camp.pending.size() == 2 && camp.pending.getFirst().failures() == 0
            && camp.modules.size() == 1 && camp.status == CampsData.Status.ACTIVE,
            "unloaded chunks neither consume attempts nor mark spawners as removed");
        fixture.environment.loaded = true;
        fixture.finishPending(camp);
        helper.assertTrue(camp.modules.size() == 3, "pending modules place after chunks become available");
        helper.succeed();
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void removedSpawnersClearCampAndStartCooldown(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        CampsData.Camp camp = fixture.spawn();
        fixture.director.grow(camp);
        for (BlockPos pos : camp.spawners) {
            helper.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        fixture.environment.time = 500;
        fixture.director.check(100);
        helper.assertTrue(fixture.data.camps.isEmpty()
            && fixture.data.cooldowns.get(fixture.colony.id()) == 1500, "last removed spawner starts colony cooldown");
        int modules = camp.modules.size();
        for (int i = 0; i < 20; i++) {
            fixture.director.check(100);
        }
        helper.assertTrue(camp.modules.size() == modules && fixture.data.camps.isEmpty(),
            "cleared camps never grow or place queued modules, and cooldown prevents respawning");
        helper.assertTrue(helper.getLevel().getBlockState(camp.chests.getFirst()).is(Blocks.CHEST),
            "clearing leaves loot chests for the player");
        helper.assertFalse(fixture.director.grow(camp), "administrative grow cannot revive cleared camps");
        fixture.environment.time = 1500;
        for (int i = 0; i < 30 && fixture.data.camps.isEmpty(); i++) {
            fixture.director.check(1);
        }
        helper.assertTrue(fixture.data.camps.size() == 1, "cooldown expiry permits another camp");
        helper.succeed();
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void razedColonyLeavesDormantCamp(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        CampsData.Camp camp = fixture.spawn();
        fixture.director.grow(camp);
        fixture.colony.raze();
        fixture.director.check(100);
        helper.assertTrue(camp.status == CampsData.Status.DORMANT && camp.growth == 0
            && camp.modules.size() == 1 && camp.pending.size() == 2, "raze stops growth and pending placement");
        helper.assertFalse(fixture.director.grow(camp), "dormant camps cannot advance");
        helper.succeed();
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void savedDataRoundTripPreservesEveryField(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        CampsData.Camp camp = fixture.spawn();
        fixture.director.grow(camp);
        camp.growth = 73;
        camp.pending.set(0, new CampsData.Pending(TENT, 4));
        camp.modules.add(new CampsData.Module(TENT, camp.core.offset(-13, 2, -9), Rotation.CLOCKWISE_90,
            Mirror.FRONT_BACK, new BoundingBox(-30, -10, 50, -25, 2, 56)));
        CampsData.Camp dormant = new CampsData.Camp(UUID.randomUUID(), SMALL, UUID.randomUUID(),
            Level.NETHER, new BlockPos(-30, 80, 200), 12);
        dormant.status = CampsData.Status.DORMANT;
        dormant.stage = 2;
        dormant.spawners.add(new BlockPos(-30, 81, 200));
        fixture.data.camps.put(dormant.id, dormant);
        CampsData.Camp cleared = new CampsData.Camp(UUID.randomUUID(), SMALL, fixture.colony.id(),
            helper.getLevel().dimension(), camp.core, 20);
        fixture.data.camps.put(cleared.id, cleared);
        fixture.environment.time = 600;
        fixture.director.clear(cleared);
        CompoundTag before = fixture.data.save(new CompoundTag(), helper.getLevel().registryAccess());
        CampsData restored = CampsData.load(before.copy());
        CompoundTag after = restored.save(new CompoundTag(), helper.getLevel().registryAccess());
        helper.assertTrue(before.equals(after),
            "all fields survive NBT read/write symmetrically, including all states");
        helper.assertTrue(CampsData.of(helper.getLevel().getServer())
            == CampsData.of(helper.getLevel().getServer()), "production data comes from overworld data storage");
        helper.succeed();
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void forcedSpawnBypassesResidentsAndCooldownAndClearKeepsBlocks(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        fixture.data.cooldowns.put(fixture.colony.id(), 9999L);
        var settings = new CampsConfig.Settings(true, 4, 1, 100, 12, 16, 4, 1, 1000, 10);
        CampDirector director = fixture.director(settings);
        director.check(1);
        helper.assertTrue(fixture.data.camps.isEmpty(), "normal spawning respects residents and cooldown");
        CampsData.Camp camp = null;
        for (int i = 0; i < 30 && camp == null; i++) {
            camp = director.spawn(fixture.colony, helper.getLevel(), true).orElse(null);
        }
        helper.assertTrue(camp != null, "forced spawn bypasses population and cooldown");
        helper.assertTrue(director.clear(camp) && fixture.data.camps.isEmpty()
            && fixture.data.cooldowns.get(camp.colony) == 9999L,
            "clear forgets the camp and preserves a longer cooldown");
        helper.assertFalse(director.grow(camp), "a forgotten camp cannot grow");
        helper.assertTrue(helper.getLevel().getBlockState(camp.spawners.getFirst()).is(Blocks.SPAWNER),
            "administrative clear only changes the ledger");
        helper.getLevel().setBlock(camp.spawners.getFirst(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.assertTrue(camp.status == CampsData.Status.ACTIVE, "the former camp no longer watches block changes");
        helper.succeed();
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void spawningRulePausesCreationGrowthAndPlacement(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        var rule = helper.getLevel().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean previous = rule.get();
        try {
            rule.set(false, helper.getLevel().getServer());
            fixture.director.check(100);
            helper.assertTrue(fixture.data.camps.isEmpty(), "disabled mob spawning prevents new camps");
            rule.set(true, helper.getLevel().getServer());
            CampsData.Camp camp = fixture.spawn();
            fixture.director.grow(camp);
            rule.set(false, helper.getLevel().getServer());
            fixture.director.check(100);
            helper.assertTrue(camp.stage == 1 && camp.growth == 0 && camp.modules.size() == 1
                && camp.pending.size() == 2, "disabled mob spawning pauses growth and construction");
        } finally {
            rule.set(previous, helper.getLevel().getServer());
        }
        helper.succeed();
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void obstructedPendingIsDiscardedOnlyAfterAttemptLimit(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        CampsData.Camp camp = fixture.spawn();
        var definition = CampDefinitions.all().get(SMALL);
        // An origin ring entirely inside the existing core leaves no room for another module.
        var cramped = new CampDefinitions.Definition(SMALL, 0, 0, definition.stages());
        var config = new CampsConfig.Settings(true, 0, 1, 100, 12, 16, 4, 1, 1000, 1);
        var director = new CampDirector(helper.getLevel().getServer(), fixture.data, config,
            Map.of(SMALL, cramped), fixture.environment);
        director.grow(camp);
        fixture.environment.active = false;
        director.check(0);
        helper.assertTrue(camp.pending.size() == 2 && camp.pending.getFirst().failures() == 1,
            "a loaded but obstructed search consumes one attempt");
        director.check(0);
        helper.assertTrue(camp.pending.size() == 1 && camp.pending.getFirst().failures() == 0,
            "exceeding the limit discards just the attempted module");
        director.grow(camp);
        director.grow(camp);
        helper.assertTrue(camp.stage == 3 && !director.grow(camp), "growth stops at the last definition stage");
        helper.succeed();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(FolkwaysHostileCampsMod.ID, path);
    }

    private static final class TestEnvironment implements CampDirector.Environment {
        final GameTestHelper helper;
        final UUID colony;
        final RandomSource random = RandomSource.create(913);
        boolean active = true;
        boolean loaded = true;
        long time = 100;

        TestEnvironment(GameTestHelper helper, UUID colony) {
            this.helper = helper;
            this.colony = colony;
        }

        @Override
        public boolean active(ServerLevel level, UUID target) {
            return active && colony.equals(target) && level == helper.getLevel();
        }

        @Override
        public boolean loaded(ServerLevel level, BlockPos pos) {
            BlockPos first = helper.absolutePos(new BlockPos(1, 0, 1));
            BlockPos last = helper.absolutePos(new BlockPos(62, 0, 62));
            return loaded && pos.getX() >= Math.min(first.getX(), last.getX())
                && pos.getX() <= Math.max(first.getX(), last.getX())
                && pos.getZ() >= Math.min(first.getZ(), last.getZ())
                && pos.getZ() <= Math.max(first.getZ(), last.getZ()) && level.hasChunkAt(pos);
        }

        @Override
        public long time(MinecraftServer server) {
            return time;
        }

        @Override
        public RandomSource random(ServerLevel level) {
            return random;
        }
    }

    private static final class Fixture {
        final GameTestHelper helper;
        final Colony colony;
        final BlockPos anchor;
        final CampsData data = new CampsData();
        final TestEnvironment environment;
        final CampDirector director;

        Fixture(GameTestHelper helper) {
            this.helper = helper;
            var rule = helper.getLevel().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
            boolean spawning = rule.get();
            rule.set(true, helper.getLevel().getServer());
            Cleanup.on(helper, () -> rule.set(spawning, helper.getLevel().getServer()));
            colony = ColonyGround.found(helper.getLevel());
            Cleanup.on(helper, colony::raze);
            // director_platform provides only a floating grass layer. Support the inlaid floors.
            for (BlockPos pos : BlockPos.betweenClosed(1, 7, 1, 62, 7, 62)) {
                helper.getLevel().setBlock(helper.absolutePos(pos), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            anchor = helper.absolutePos(new BlockPos(32, 9, 32));
            helper.assertTrue(colony.hold(id("test/territory"), new Claimed.Area(Set.of(
                WorldPos.of(helper.getLevel(), anchor), WorldPos.of(helper.getLevel(), anchor.offset(-1, 0, 0)),
                WorldPos.of(helper.getLevel(), anchor.offset(1, 0, 0))))).isPresent(), "fixture holds territory cells");
            environment = new TestEnvironment(helper, colony.id());
            director = director(new CampsConfig.Settings(true, 0, 1, 100, 12, 16, 4, 1, 1000, 10));
        }

        CampDirector director(CampsConfig.Settings config) {
            return new CampDirector(helper.getLevel().getServer(), data, config,
                Map.of(SMALL, CampDefinitions.all().get(SMALL)), environment);
        }

        CampsData.Camp spawn() {
            for (int i = 0; i < 30 && data.camps.isEmpty(); i++) {
                director.check(1);
            }
            helper.assertTrue(data.camps.size() == 1, "director finds a legal site for the active colony");
            return data.camps.values().iterator().next();
        }

        void finishPending(CampsData.Camp camp) {
            for (int i = 0; i < 80 && !camp.pending.isEmpty(); i++) {
                director.check(0);
            }
            helper.assertTrue(camp.pending.isEmpty(), "pending modules fit on the platform");
        }

        void assertSpacing(CampsData.Camp camp) {
            for (int i = 0; i < camp.modules.size(); i++) {
                for (int j = i + 1; j < camp.modules.size(); j++) {
                    helper.assertTrue(CampSites.separated(camp.modules.get(i).box(), camp.modules.get(j).box()),
                        "every module pair has at least two clear horizontal blocks");
                }
                BoundingBox box = camp.modules.get(i).box();
                for (int x = box.minX(); x <= box.maxX(); x++) {
                    for (int z = box.minZ(); z <= box.maxZ(); z++) {
                        double dx = (double) x - anchor.getX();
                        double dz = (double) z - anchor.getZ();
                        helper.assertTrue(dx * dx + dz * dz >= 4 * 4, "all module columns respect claim distance");
                    }
                }
            }
        }
    }
}
