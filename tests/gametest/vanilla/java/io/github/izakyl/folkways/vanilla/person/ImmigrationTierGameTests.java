package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.front.engine.colony.Endorsements;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.Fields;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.living.ImmigrationTier;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import io.github.izakyl.folkways.vanilla.person.living.LivingNeed;
import io.github.izakyl.folkways.vanilla.person.living.SettlerNeed;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ImmigrationTierGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ImmigrationTierGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void thresholdsAreCumulative(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        for (int population : List.of(0, 1, 4, 5, 9, 10, 19, 20, 100)) {
            var tier = ImmigrationTier.at(access, population);
            helper.assertValueEqual(tier.averageBedroomGrade(), population < 5 ? Optional.empty() : Optional.of(1.0), "grade");
            helper.assertValueEqual(tier.averageMood(), population < 5 ? Optional.empty()
                : Optional.of(population < 10 ? 50.0 : population < 20 ? 55.0 : 60.0), "mood");
            helper.assertValueEqual(tier.averageBedSafety(), population < 10 ? Optional.empty() : Optional.of(2.0), "safety");
            helper.assertValueEqual(tier.averageBedroomComfort(), population < 20 ? Optional.empty() : Optional.of(0.0), "comfort");
        }
        long base = FolkwaysVanillaConfig.settlerIntervalTicks();
        helper.assertValueEqual(SettlerQueue.ticksPerSettler(4), base * 2, "soft population curve");
        helper.assertValueEqual(SettlerQueue.ticksPerSettler(20), base * 6, "large colony curve");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void missingConditionsHaveDistinctNotices(GameTestHelper helper) throws Exception {
        var server = helper.getLevel().getServer();
        var colony = Colonies.mint(server);
        var resident = PersonBody.RESIDENT.get().create(helper.getLevel());
        var position = helper.absolutePos(new BlockPos(2, 2, 2));
        resident.moveTo(position.getX(), position.getY(), position.getZ());
        helper.getLevel().addFreshEntity(resident);
        try {
            colony.hold(PersonContent.ID, Claimed.Entity.of(resident)).orElseThrow();
            var living = colony.service(LivingContent.ID, Object.class).orElseThrow();
            var assign = living.getClass().getDeclaredMethod("assignMood", java.util.UUID.class);
            assign.setAccessible(true);
            var mood = assign.invoke(living, resident.id());
            var value = mood.getClass().getDeclaredField("value");
            value.setAccessible(true);
            value.setDouble(mood, 49);
            var needs = LivingContent.settlerNeeds(colony, server, 20);
            helper.assertValueEqual(needs.stream().map(SettlerNeed::kind).toList(), List.of(LivingNeed.values()), "all conditions");
            for (var need : needs) {
                helper.assertFalse(need.met(20), "missing " + need.kind());
                helper.assertValueEqual(need.asRefusal(20).key(), need.kind().translationKey(), "specific notice");
            }
        } finally {
            resident.discard();
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void workforceShowsCurrentRequirements(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            var panel = colony.service(LivingContent.ID,
                io.github.izakyl.folkways.core.front.api.ColonyPanel.class).orElseThrow();
            var rows = panel.rows(io.github.izakyl.folkways.core.front.api.ColonyPanel.Page.RESIDENTS,
                colony.view(level));
            helper.assertValueEqual(rows.size(), 2, "only active requirements");
            helper.assertValueEqual(LivingContent.settlerNeeds(colony, level.getServer(), 0).size(), 2,
                "display matches admission requirements");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void emptyColonyMeetsAverages(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var colony = Colonies.mint(server);
        try {
            var needs = LivingContent.settlerNeeds(colony, server, 20);
            helper.assertValueEqual(needs.stream().map(SettlerNeed::kind).toList(),
                List.of(LivingNeed.values()), "only beds, food and colony averages are required");
            for (var need : needs.subList(2, needs.size())) {
                helper.assertTrue(need.met(0, 2), "empty colony satisfies " + need.kind());
            }
            helper.assertFalse(needs.getFirst().met(0), "a free registered bed is still required");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "immigration_averages",
        timeoutTicks = 200)
    public static void averagesIncludeResidentsWithoutBeds(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var colony = Colonies.mint(server);
        var a = PersonBody.RESIDENT.get().create(level);
        var b = PersonBody.RESIDENT.get().create(level);
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        for (int x = 0; x <= 5; x++) {
            for (int z = 0; z <= 5; z++) {
                level.setBlockAndUpdate(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(origin.offset(x, 3, z), x == 0 || x == 5 || z == 0 || z == 5
                    ? Blocks.STONE.defaultBlockState() : Blocks.GLOWSTONE.defaultBlockState());
                for (int y = 0; y < 3; y++) {
                    level.setBlockAndUpdate(origin.offset(x, y, z), x == 0 || x == 5 || z == 0 || z == 5
                        ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
        BlockPos bed = origin.offset(1, 0, 1);
        BlockPos door = origin.offset(2, 0, 0);
        placeBed(level, bed);
        level.setBlockAndUpdate(door.north().below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(door, Blocks.OAK_DOOR.defaultBlockState());
        level.setBlockAndUpdate(door.above(), Blocks.OAK_DOOR.defaultBlockState()
            .setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        level.setBlockAndUpdate(origin.offset(3, 0, 3), Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(2, 0, 3), Blocks.RED_CARPET.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(4, 0, 3), Blocks.POTTED_DANDELION.defaultBlockState());
        Cleanup.on(helper, () -> {
            a.discard();
            b.discard();
            colony.raze();
        });
        for (var resident : List.of(a, b)) {
            resident.moveTo(origin.getX() + 2, origin.getY(), origin.getZ() + 2);
            level.addFreshEntity(resident);
            colony.hold(PersonContent.ID, Claimed.Entity.of(resident)).orElseThrow();
        }
        WorldPos claimed = WorldPos.of(level, bed);
        var rooms = HousingRooms.of(colony.id()).orElseThrow();
        helper.startSequence().thenWaitUntil(() -> {
            // Light is propagated asynchronously; do not start the colony's first bed survey
            // until all of the room's sampled cells are lit.
            for (int x = 1; x <= 4; x++) {
                for (int z = 1; z <= 4; z++) {
                    BlockPos at = origin.offset(x, 0, z);
                    if (level.getBlockState(at).is(Blocks.CHEST)) {
                        at = at.above();
                    }
                    helper.assertTrue(level.getBrightness(LightLayer.BLOCK, at) >= 8, "bedroom lighting is ready");
                }
            }
        }).thenExecute(() -> {
            colony.hold(LivingContent.BED, new Claimed.Block(claimed)).orElseThrow();
            LivingContent.arrivalBed(colony, a.id(), claimed);
        }).thenWaitUntil(() -> {
            rooms.request(level, bed);
            rooms.tick();
            var room = rooms.get(level, bed);
            if (room.grade() == HousingRooms.Grade.NOT_A_ROOM && room.problem().equals("light")) {
                // A light update may still have been in flight during the first survey.
                // Drop only this test colony's stale bedroom reading, so the next tick resamples it.
                rooms.retain(level, Set.of());
            }
            helper.assertTrue(room.grade().tier > 0, "the claimed bed has a surveyed room: " + room);
        }).thenExecute(() -> {
            int grade = rooms.get(level, bed).grade().tier;
            var needs = LivingContent.settlerNeeds(colony, server, 10);
            var bedroom = needs.stream().filter(n -> n.kind() == LivingNeed.AVERAGE_BEDROOM_GRADE)
                .findFirst().orElseThrow();
            var safety = needs.stream().filter(n -> n.kind() == LivingNeed.AVERAGE_BED_SAFETY)
                .findFirst().orElseThrow();
            helper.assertValueEqual(bedroom.have(), grade / 2.0, "bedless resident counts as zero grade");
            helper.assertValueEqual(safety.have(), Fields.value(level, Fields.SAFETY, bed) / 2.0,
                "bedless resident counts as zero safety");
            helper.assertTrue(bedroom.met(2, 2) == bedroom.met(2), "average does not scale with arrivals");
            BlockPos free = origin.offset(6, 0, 1);
            placeBed(level, free);
            WorldPos outside = WorldPos.of(level, free);
            colony.hold(LivingContent.BED, new Claimed.Block(outside)).orElseThrow();
            helper.assertTrue(LivingContent.arrivalBeds(colony, server).contains(outside),
                "an unsurveyed free bed is still an arrival bed");
        }).thenSucceed();
    }

    private static void placeBed(ServerLevel level, BlockPos bed) {
        level.setBlock(bed, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH), 2);
        level.setBlock(bed.south(), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH)
            .setValue(BedBlock.PART, BedPart.HEAD), 2);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void waitingSiblingsJoinTogether(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var family = config("FAMILY_ARRIVAL_CHANCE");
        var cousin = config("COUSIN_CHANCE");
        double oldFamily = family.get(), oldCousin = cousin.get();
        try {
            family.set(1.0);
            cousin.set(0.0);
            for (int z : List.of(1, 3)) {
                BlockPos bed = helper.absolutePos(new BlockPos(1, 1, z));
                level.setBlock(bed, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST), 2);
                level.setBlock(bed.east(), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST)
                    .setValue(BedBlock.PART, BedPart.HEAD), 2);
                colony.hold(LivingContent.BED, new Claimed.Block(WorldPos.of(level, bed))).orElseThrow();
            }
            BlockPos chest = helper.absolutePos(new BlockPos(4, 1, 1));
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            ((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.BREAD, 64));
            colony.stores(PersonContent.ID, level.dimension(), List.of(WorldPos.of(level, chest)));
            var data = ColonyData.find(level.getServer(), colony.id()).orElseThrow();
            data.inventory().advance(level, data.works(), Map.of());
            var people = colony.service(PersonContent.ID, PersonPresence.class).orElseThrow();
            var field = PersonPresence.class.getDeclaredField("settlers");
            field.setAccessible(true);
            var queue = (SettlerQueue) field.get(people);
            queue.gather(0, 0);
            queue.gather(2L * FolkwaysVanillaConfig.settlerIntervalTicks(), 0);
            helper.assertValueEqual(queue.waiting(), 2, "two waiting");
            var result = Endorsements.called(level, colony, helper.makeMockPlayer(GameType.SURVIVAL), PersonBody.ID);
            helper.assertFalse(result.refused(), "admission succeeds: " + result);
            helper.assertValueEqual(queue.waiting(), 0, "both waiting settlers consumed");
            helper.assertValueEqual(colony.residents().size(), 2, "both enrolled");
            var a = (ResidentEntity) level.getEntity(colony.residents().getFirst().id());
            var b = (ResidentEntity) level.getEntity(colony.residents().getLast().id());
            helper.assertValueEqual(a.family().get(b.id()), ResidentEntity.Family.SIBLING, "first sibling");
            helper.assertValueEqual(b.family().get(a.id()), ResidentEntity.Family.SIBLING, "second sibling");
            helper.assertTrue(LivingContent.arrivalBeds(colony, level.getServer()).isEmpty(), "both beds assigned");
            a.discard();
            b.discard();
        } finally {
            family.set(oldFamily);
            cousin.set(oldCousin);
            colony.raze();
        }
        helper.succeed();
    }

    private static ModConfigSpec.DoubleValue config(String name) throws Exception {
        var field = FolkwaysVanillaConfig.class.getDeclaredField(name);
        field.setAccessible(true);
        return (ModConfigSpec.DoubleValue) field.get(null);
    }
}
