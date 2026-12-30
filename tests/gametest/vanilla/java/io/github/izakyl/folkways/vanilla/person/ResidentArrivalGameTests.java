package io.github.izakyl.folkways.vanilla.person;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.Attempt;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.store.api.ColonyStores;
import io.github.izakyl.folkways.core.testing.Levels;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.Endorsed;
import io.github.izakyl.folkways.core.front.api.Endorsement;
import io.github.izakyl.folkways.core.front.engine.colony.Endorsements;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import io.github.izakyl.folkways.vanilla.person.living.LivingNeed;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ResidentArrivalGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ResidentArrivalGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void workforceAdmitsAtWillOnlyInCreative(GameTestHelper helper) {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        var survival = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "survival"),
            ClientInformation.createDefault());
        var creative = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "creative"),
            ClientInformation.createDefault()) {
            @Override
            public boolean isCreative() {
                return true;
            }
        };
        BlockPos chest = helper.absolutePos(new BlockPos(4, 1, 1));
        creative.setPos(Vec3.atBottomCenterOf(chest.above()));
        try {
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            var store = colony.hold(ColonyStores.ID, new Claimed.Block(WorldPos.of(level, chest))).orElseThrow();
            var presence = colony.service(PersonContent.ID, PersonPresence.class).orElseThrow();
            helper.assertValueEqual(presence.waiting(), 0, "nobody is waiting");
            var button = (Card.Act.Run) presence.rows(ColonyPanel.Page.RESIDENTS, colony.view(level))
                .getFirst().acts().getFirst();

            var refused = presence.act(survival, button.routine(), button.arguments()).orElseThrow();
            helper.assertValueEqual(refused.getFirst().detail(), Notice.of(ImmigrationRefusal.NOBODY_WAITING).key(),
                "Survival still requires someone in the queue");
            helper.assertTrue(colony.residents().isEmpty(), "the refused admission adds nobody");

            var admitted = presence.act(creative, button.routine(), button.arguments()).orElseThrow();
            helper.assertTrue(admitted.isEmpty(), "Creative can admit with no queue, bed or food");
            helper.assertValueEqual(colony.residents().size(), 1, "the first resident joins immediately");

            colony.release(store.id(), ClaimRelease.LET_GO);
            var admittedAgain = presence.act(creative, button.routine(), button.arguments()).orElseThrow();
            helper.assertTrue(admittedAgain.isEmpty(), "Creative can admit again in the same tick without a claimed site");
            helper.assertValueEqual(colony.residents().size(), 2, "the second resident joins immediately");
        } finally {
            for (var who : colony.residents()) {
                resident(level, who.id()).discard();
            }
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void incompleteInventoryWaitsForTheImmigrationFoodGate(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        try {
            WorldPos store = supplyOneBed(helper, colony);
            ColonyData data = ColonyData.find(level.getServer(), colony.id()).orElseThrow();
            data.inventory().advance(level, data.works(), Map.of());
            var food = LivingContent.settlerNeeds(colony, level.getServer()).stream()
                .filter(need -> need.kind() == LivingNeed.FOOD)
                .findFirst().orElseThrow();
            helper.assertTrue(food.met(0), "the observed food count alone exceeds the requirement");
            var queue = colony.service(PersonContent.ID, PersonPresence.class).orElseThrow();
            var queueField = PersonPresence.class.getDeclaredField("settlers");
            queueField.setAccessible(true);
            var waitingField = SettlerQueue.class.getDeclaredField("waiting");
            waitingField.setAccessible(true);
            waitingField.setInt(queueField.get(queue), 1);
            int waiting = queue.waiting();
            helper.assertTrue(waiting > 0, "a settler is waiting");
            data.inventory().changed(Stash.at(store));
            helper.assertFalse(colony.inventory().snapshot().coverage().complete(), "dirty food is incomplete");
            var asked = new Endorsement.Called(colony, colony.view(level),
                helper.makeMockPlayer(GameType.SURVIVAL), helper.absolutePos(new BlockPos(1, 1, 1)), PersonBody.ID);
            var answer = new Immigration().answer(asked).orElseThrow();
            helper.assertTrue(answer instanceof Endorsed.Pending,
                "last-known sufficient food waits while coverage is incomplete");
            data.inventory().advance(level, data.works(), Map.of());
            queue.tick(level.getServer());
            helper.assertTrue(queue.waiting() == waiting - 1 && !colony.residents().isEmpty(),
                "the pending admission retries after the observation is published");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void settlersWaitAndRecheckTheirLandingWithoutAPlayer(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
            level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
            helper.assertValueEqual(Settlers.admit(colony, level, at).refusal().orElseThrow().key(),
                Notice.of(ImmigrationRefusal.NOBODY_WAITING).key(), "a call without a player needs a waiting settler");

            WorldPos store = supplyOneBed(helper, colony);
            var data = ColonyData.find(level.getServer(), colony.id()).orElseThrow();
            data.inventory().advance(level, data.works(), Map.of());
            var people = colony.service(PersonContent.ID, PersonPresence.class).orElseThrow();
            var field = PersonPresence.class.getDeclaredField("settlers");
            field.setAccessible(true);
            var queue = (SettlerQueue) field.get(people);
            long now = level.getServer().overworld().getDayTime();
            queue.gather(now - FolkwaysVanillaConfig.settlerIntervalTicks(), 0);
            queue.gather(now, 0);
            helper.assertValueEqual(Settlers.waiting(colony), 1, "one waiting settler");

            data.inventory().changed(Stash.at(store));
            helper.assertTrue(Settlers.admit(colony, level, at) instanceof Attempt.Pending, "food is being counted");
            level.setBlockAndUpdate(at.above(), Blocks.STONE.defaultBlockState());
            data.inventory().advance(level, data.works(), Map.of());
            people.tick(level.getServer());
            helper.assertTrue(colony.residents().isEmpty(), "the retry checks clearance again");
            helper.assertValueEqual(Settlers.waiting(colony), 1, "blocked arrivals keep their place");

            level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
            data.inventory().changed(Stash.at(store));
            helper.assertTrue(Settlers.admit(colony, level, at) instanceof Attempt.Pending, "a new request can wait");
            data.inventory().advance(level, data.works(), Map.of());
            people.tick(level.getServer());
            helper.assertValueEqual(Settlers.waiting(colony), 0, "one place consumed");
            helper.assertValueEqual(colony.residents().size(), 1, "one resident admitted automatically");
            helper.assertValueEqual(resident(level, colony.residents().getFirst().id()).blockPosition(), at,
                "the supplied arrival site survives a retry");
            helper.assertTrue(LivingContent.arrivalBeds(colony, level.getServer()).isEmpty(), "bed assigned");
        } finally {
            for (var who : colony.residents()) {
                resident(level, who.id()).discard();
            }
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 180)
    public static void arrivalsFollowTheColonyUntilTheyAreSetApart(GameTestHelper helper) {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        List<ResidentEntity> people = new ArrayList<>();
        for (int z : new int[]{1, 3, 5}) {
            BlockPos foot = helper.absolutePos(new BlockPos(1, 1, z));
            level.setBlock(foot, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST), 2);
            level.setBlock(foot.east(), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST)
                .setValue(BedBlock.PART, BedPart.HEAD), 2);
            colony.hold(LivingContent.BED, new Claimed.Block(WorldPos.of(level, foot))).orElseThrow();
        }
        BlockPos chest = helper.absolutePos(new BlockPos(4, 1, 1));
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.BREAD, 64));
        colony.stores(PersonContent.ID, level.dimension(), List.of(WorldPos.of(level, chest)));
        var queue = colony.service(PersonContent.ID, PersonPresence.class).orElseThrow();
        // Start this colony's clock far enough back to gather two settlers on its next sweep.
        long day = level.getServer().overworld().getDayTime();
        try {
            level.getServer().overworld().setDayTime(day - 3L * FolkwaysVanillaConfig.settlerIntervalTicks());
            queue.tick(level.getServer());
        } finally {
            level.getServer().overworld().setDayTime(day);
        }
        Vocation trade = Vocations.all().getFirst();
        Levels.work(colony, GroupTree.COLONY, trade.id(), false, Keenness.FIRST);
        ModConfigSpec.DoubleValue chance = FolkwaysVanillaConfig.SPEC.getValues().get("immigration.familyArrivalChance");
        helper.runAfterDelay(105, () -> {
            double oldChance = chance.get();
            try {
                // This test compares separate admissions; paired admissions have their own GameTest.
                chance.set(0.0);
                queue.tick(level.getServer());
                helper.assertTrue(queue.waiting() >= 2, "settlers have gathered through the real queue");
                var player = helper.makeMockPlayer(GameType.SURVIVAL);
                var firstAttempt = Endorsements.called(level, colony, player, PersonBody.ID);
                helper.assertTrue(firstAttempt instanceof Attempt.Went, "the supplied colony admits a human: " + firstAttempt);
                ResidentEntity first = resident(level, colony.residents().getFirst().id());
                people.add(first);
                assertRule(helper, first, trade, false, Keenness.FIRST);
                var known = first.licences().trade(trade).orElseThrow();
                first.licences().allow(known, true);
                first.licences().setKeenness(known, Keenness.SECOND);
                Levels.work(colony, GroupTree.COLONY, trade.id(), false, Keenness.FOURTH);
                assertRule(helper, first, trade, true, Keenness.SECOND);
                first.licences().setOwn(known, WorkRule.FOLLOW);
                assertRule(helper, first, trade, false, Keenness.FOURTH);
                var secondAttempt = Endorsements.called(level, colony, player, PersonBody.ID);
                helper.assertTrue(secondAttempt instanceof Attempt.Went, "the next human also joins: " + secondAttempt);
                ResidentEntity second = colony.residents().stream().filter(who -> !who.id().equals(first.id()))
                    .map(who -> resident(level, who.id())).findFirst().orElseThrow();
                people.add(second);
                assertRule(helper, second, trade, false, Keenness.FOURTH);
                helper.succeed();
            } finally {
                chance.set(oldChance);
                people.forEach(Entity::discard);
                colony.raze();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void personalChangesSurviveEntityReloadAndMaidLooks(GameTestHelper helper) {
        Colony colony = Colonies.mint(helper.getLevel().getServer());
        Vocation trade = Vocations.all().getFirst();
        Levels.work(colony, GroupTree.COLONY, trade.id(), false, Keenness.FIRST);
        ResidentEntity person = spawn(helper);
        var maid = ResourceKey.create(ResidentLooks.REGISTRY,
            ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "maid/touhou/reimu"));
        person.setLookId(maid);
        try {
            colony.hold(PersonContent.ID, Claimed.Entity.of(person)).orElseThrow();
            assertRule(helper, person, trade, false, Keenness.FIRST);
            var known = person.licences().trade(trade).orElseThrow();
            person.licences().allow(known, true);
            person.licences().setKeenness(known, Keenness.SECOND);
            CompoundTag saved = person.saveWithoutId(new CompoundTag());
            person.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            ResidentEntity loaded = PersonBody.RESIDENT.get().create(helper.getLevel());
            loaded.load(saved);
            helper.assertValueEqual(loaded.lookId().orElseThrow(), maid, "maid appearance round trips with a human");
            colony.entered(loaded);
            assertRule(helper, loaded, trade, true, Keenness.SECOND);
            loaded.setLookId(ResourceKey.create(ResidentLooks.REGISTRY,
                ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "alex_slim")));
            colony.entered(loaded);
            assertRule(helper, loaded, trade, true, Keenness.SECOND);
            helper.assertTrue(colony.claimOf(loaded.id()).isPresent(), "reload keeps the existing holding");
        } finally {
            person.discard();
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void refusedAdmissionsKeepPersonalRulesAndRejoiningDropsThem(GameTestHelper helper) {
        Colony first = Colonies.mint(helper.getLevel().getServer());
        Colony second = Colonies.mint(helper.getLevel().getServer());
        Vocation trade = Vocations.all().getFirst();
        ResidentEntity person = spawn(helper);
        try {
            first.hold(PersonContent.ID, Claimed.Entity.of(person)).orElseThrow();
            assertRule(helper, person, trade, true, Keenness.DEFAULT);
            var known = person.licences().trade(trade).orElseThrow();
            person.licences().allow(known, true);
            person.licences().setKeenness(known, Keenness.SECOND);
            Levels.work(first, GroupTree.COLONY, trade.id(), false, Keenness.FIRST);
            Levels.work(second, GroupTree.COLONY, trade.id(), false, Keenness.FOURTH);
            helper.assertTrue(first.hold(PersonContent.ID, Claimed.Entity.of(person)).isEmpty(), "duplicate admission fails");
            helper.assertTrue(second.hold(PersonContent.ID, Claimed.Entity.of(person)).isEmpty(), "another colony cannot take them");
            assertRule(helper, person, trade, true, Keenness.SECOND);
            int held = second.claims().size();
            helper.assertTrue(second.hold(PersonContent.ID, new Claimed.Entity(UUID.randomUUID(), PersonBody.ID)).isEmpty(),
                "a new human must be loaded to join");
            helper.assertTrue(second.claims().size() == held, "offline failure adds no holding");
            first.release(first.claimOf(person.id()).orElseThrow().id(), ClaimRelease.LET_GO);
            second.hold(PersonContent.ID, Claimed.Entity.of(person)).orElseThrow();
            assertRule(helper, person, trade, false, Keenness.FOURTH);
        } finally {
            person.discard();
            first.raze();
            second.raze();
        }
        helper.succeed();
    }

    private static WorldPos supplyOneBed(GameTestHelper helper, Colony colony) {
        var level = helper.getLevel();
        BlockPos foot = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(foot, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST), 2);
        level.setBlock(foot.east(), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST)
            .setValue(BedBlock.PART, BedPart.HEAD), 2);
        colony.hold(LivingContent.BED, new Claimed.Block(WorldPos.of(level, foot))).orElseThrow();
        BlockPos chest = helper.absolutePos(new BlockPos(4, 1, 1));
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.BREAD, 64));
        WorldPos store = WorldPos.of(level, chest);
        colony.stores(PersonContent.ID, level.dimension(), List.of(store));
        return store;
    }

    private static ResidentEntity spawn(GameTestHelper helper) {
        ResidentEntity person = PersonBody.RESIDENT.get().create(helper.getLevel());
        person.moveTo(helper.absolutePos(new BlockPos(1, 2, 1)).getCenter());
        helper.getLevel().addFreshEntity(person);
        return person;
    }

    private static ResidentEntity resident(net.minecraft.server.level.ServerLevel level, UUID id) {
        return (ResidentEntity) level.getEntity(id);
    }

    private static void assertRule(GameTestHelper helper, ResidentEntity person, Vocation trade,
            boolean allowed, Keenness priority) {
        var known = person.licences().trade(trade).orElseThrow();
        helper.assertTrue(person.licences().allows(known) == allowed && person.licences().keennessOf(known) == priority,
            "resident work settings must be " + allowed + ", " + priority);
    }
}
