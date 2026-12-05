package io.github.izakyl.folkways.vanilla.cookery.seeds;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.inventory.internal.InventoryObservations;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.runtime.HoldingFixture;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.internal.Commit;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.compost.SeedBudget;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class GrassSourcesGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) { event.register(GrassSourcesGameTests.class); }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void grassIndexObservesNewAndRemovedGrass(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos first = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockPos second = first.east();
        level.setBlockAndUpdate(first, Blocks.GRASS_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(second, Blocks.GRASS_BLOCK.defaultBlockState());
        try (GrassIndex index = new GrassIndex(level, Set.of(first, second))) {
            helper.assertTrue(index.first().isEmpty(), "empty geometry is indexed");
            level.setBlockAndUpdate(second.above(), Blocks.SHORT_GRASS.defaultBlockState());
            helper.assertValueEqual(index.first(), Optional.of(second), "new grass is indexed immediately");
            level.setBlockAndUpdate(first.above(), Blocks.SHORT_GRASS.defaultBlockState());
            level.removeBlock(second.above(), false);
            helper.assertValueEqual(index.first(), Optional.of(first), "removed grass is not retained");
            level.removeBlock(first.above(), false);
            helper.assertTrue(index.first().isEmpty(), "the last grass disappears");
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void realShortGrassNeedsTheRealHeadSlotAndDeliversNativeModSeeds(GameTestHelper helper) {
        try (Fixture rig = new Fixture(helper)) {
            rig.body.pack().setItem(0, new ItemStack(ModItems.STRAW_HAT.get()));
            rig.level.setBlock(rig.center.above(), Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_ALL);
            helper.assertTrue(GrassSources.gather(rig.level, rig.worker, rig.center.above(), rig.allowed) instanceof Outcome.Failed,
                "a pack-only hat does not satisfy the native HEAD condition");
            helper.assertTrue(rig.level.getBlockState(rig.center.above()).is(Blocks.SHORT_GRASS), "refused work leaves grass intact");
            rig.wearHat();
            int modSeeds = 0;
            int harvested = 0;
            for (BlockPos ground : rig.allowed) {
                rig.level.setBlock(ground.above(), Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_ALL);
                Outcome.Done done = (Outcome.Done) GrassSources.gather(rig.level, rig.worker, ground.above(), rig.allowed);
                modSeeds += done.made().stream().filter(stack -> stack.is(TagMod.COOKERY_MOD_SEEDS)).mapToInt(ItemStack::getCount).sum();
                if (++harvested >= 128) {
                    break;
                }
            }
            helper.assertTrue(modSeeds > 0, "full native short-grass loot and GLM actually produce Cookery seeds");
            helper.assertTrue(rig.body.getItemBySlot(EquipmentSlot.HEAD).is(TagMod.STRAW_HAT)
                && Goods.countIn(rig.body.pack(), Goods.specOf(ModItems.STRAW_HAT.get().getDefaultInstance())) == 0,
                "one real worn hat supplies the effect without a cargo copy");
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void nativeBonemealSpendsOneActualItemAndOnlyRestoresTheAuthorizedPatch(GameTestHelper helper) {
        try (Fixture rig = new Fixture(helper)) {
            helper.assertTrue(GrassSources.safeRestore(rig.level, rig.center, rig.allowed), "the native random-walk footprint is fully authorized");
            rig.body.pack().setItem(0, new ItemStack(Items.BONE_MEAL));
            helper.assertTrue(Commit.run(rig.level, rig.restore(), rig.worker) instanceof Outcome.Done, "real BoneMealItem API completes");
            helper.assertValueEqual(Goods.countIn(rig.body.pack(), Goods.specOf(Items.BONE_MEAL.getDefaultInstance())), 0L,
                "native growth spends exactly one supplied bone meal");
            helper.assertTrue(rig.allowed.stream().anyMatch(cell -> rig.level.getBlockState(cell.above()).is(Blocks.SHORT_GRASS)),
                "the original bonemeal feature creates real collectible grass");
            for (int offset = -8; offset <= 8; offset++) {
                helper.assertTrue(rig.level.getBlockState(rig.center.offset(8, 1, offset)).isAir()
                    && rig.level.getBlockState(rig.center.offset(-8, 1, offset)).isAir()
                    && rig.level.getBlockState(rig.center.offset(offset, 1, 8)).isAir()
                    && rig.level.getBlockState(rig.center.offset(offset, 1, -8)).isAir(), "the unregistered ring stays untouched");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void missingBoundaryOrNonFlatSoilRefusesGrowthAndReturnsBoneMeal(GameTestHelper helper) {
        try (Fixture rig = new Fixture(helper)) {
            rig.body.pack().setItem(0, new ItemStack(Items.BONE_MEAL));
            rig.allowed.remove(rig.center.offset(7, 0, 7));
            helper.assertTrue(Commit.run(rig.level, rig.restore(), rig.worker) instanceof Outcome.Failed, "one unregistered cell makes native growth unsafe");
            helper.assertValueEqual(Goods.countIn(rig.body.pack(), Goods.specOf(Items.BONE_MEAL.getDefaultInstance())), 1L,
                "refusal returns exactly the original bone meal");
            rig.allowed.add(rig.center.offset(7, 0, 7));
            rig.level.setBlock(rig.center.offset(2, -1, 2), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            helper.assertTrue(!GrassSources.safeRestore(rig.level, rig.center, rig.allowed), "downward grass paths cannot escape the authorized plane");
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void realColonyGrassZonePublishesDemandBeforeBorrowingAndStillRequiresANativeHatAtCommit(GameTestHelper helper) {
        try (Fixture rig = new Fixture(helper)) {
            rig.mark(false);
            rig.level.setBlock(rig.center.above(), Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_ALL);
            rig.body.pack().setItem(0, new ItemStack(ModItems.STRAW_HAT.get()));
            rig.presence.refresh(rig.level.getServer());
            Node waiting = rig.source();
            helper.assertTrue(waiting.planned(rig.level).isEmpty(), "a real grass task can request its first shared hat before one is worn");
            helper.assertTrue(Commit.run(rig.level, waiting, rig.worker) instanceof Outcome.Failed,
                "publishing demand does not bypass the native HEAD requirement at execution");
            waiting.ended(rig.level, Ending.REVOKED);
            rig.wearHat();
            Node gather = rig.source();
            helper.assertTrue(gather.worker().orElseThrow().equals(rig.body.id()), "only the real hat-wearing farmer is assigned");
            helper.assertTrue(gather.planned(rig.level).isEmpty(), "the registered zone takes its exclusive turn");
            helper.assertTrue(Commit.run(rig.level, gather, rig.worker) instanceof Outcome.Done, "published source executes native collection");
            helper.assertTrue(rig.level.getBlockState(rig.center.above()).isAir(), "collection consumes the actual grass block");
            gather.ended(rig.level, Ending.DONE);
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void unmarkAndRemarkCannotReviveAnOldGrassTask(GameTestHelper helper) {
        try (Fixture rig = new Fixture(helper)) {
            UUID zone = rig.mark(false);
            rig.wearHat();
            rig.level.setBlock(rig.center.above(), Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_ALL);
            rig.presence.refresh(rig.level.getServer());
            Node old = rig.source();
            helper.assertTrue(old.planned(rig.level).isEmpty(), "the old source turn is planned");
            rig.colony.release(zone, ClaimRelease.LET_GO);
            rig.mark(false);
            rig.presence.refresh(rig.level.getServer());
            helper.assertTrue(Commit.run(rig.level, old, rig.worker) instanceof Outcome.Failed, "real unmarking rejects the old action after remarking");
            helper.assertTrue(rig.level.getBlockState(rig.center.above()).is(Blocks.SHORT_GRASS), "stale work leaves terrain untouched");
            old.ended(rig.level, Ending.REVOKED);
            Node next = rig.source();
            helper.assertTrue(next.planned(rig.level).isEmpty(), "the new generation has no permanent old lock");
            helper.assertTrue(Commit.run(rig.level, next, rig.worker) instanceof Outcome.Done, "newly registered work can collect");
            next.ended(rig.level, Ending.DONE);
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void stockRecoveredDuringTravelReturnsBoneMealWithoutGrowingGrass(GameTestHelper helper) {
        try (Fixture rig = new Fixture(helper)) {
            rig.mark(true);
            rig.wearHat();
            rig.body.pack().setItem(1, new ItemStack(Items.BONE_MEAL));
            rig.presence.refresh(rig.level.getServer());
            Node restore = rig.source();
            helper.assertTrue(restore.planned(rig.level).isEmpty(), "a real restoration turn is planned");
            rig.body.pack().setItem(2, new ItemStack(ModItems.TOMATO_SEED.get(), 64));
            helper.assertTrue(Commit.run(rig.level, restore, rig.worker) instanceof Outcome.Done, "obsolete work settles without consuming input");
            helper.assertValueEqual(Goods.countIn(rig.body.pack(), Goods.specOf(Items.BONE_MEAL.getDefaultInstance())), 1L,
                "the actual unspent bone meal is returned exactly once");
            helper.assertTrue(rig.allowed.stream().noneMatch(cell -> rig.level.getBlockState(cell.above()).is(Blocks.SHORT_GRASS)),
                "no growth occurs after the seed purpose is satisfied");
            restore.ended(rig.level, Ending.DONE);
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", batch = "cookery_grass_travel", timeoutTicks = 1200)
    public static void anAdoptedGrassSourceRemainsWantedWhileItsResidentTravelsAcrossRepeatedSweeps(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos travellingFeet = helper.absolutePos(new BlockPos(10, 1, 10)).offset(-41, 1, 0);
        ChunkPos travellingChunk = new ChunkPos(travellingFeet);
        // The 24-block template does not load this distant resident. Keep the real colony view live.
        boolean forced = !level.getForcedChunks().contains(travellingChunk.toLong())
            && level.setChunkForced(travellingChunk.x, travellingChunk.z, true);
        try {
            // GameTestServer runs without the normal 20 TPS pacing. Pump chunk tasks while
            // waiting in real time, so fast test ticks cannot outrun asynchronous generation.
            // The 30-second loading watchdog is independent of the test's tick timeout.
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            level.getServer().managedBlock(() -> {
                level.getChunkSource().pollTask();
                return level.isPositionEntityTicking(travellingFeet) || System.nanoTime() >= deadline;
            });
            helper.assertTrue(level.isPositionEntityTicking(travellingFeet),
                "the travelling resident's real chunk ticks before the sweep starts");
            for (boolean restore : List.of(false, true)) {
                try (Fixture rig = new Fixture(helper)) {
                    rig.mark(restore); rig.wearHat();
                    InventoryObservations.publish(rig.colony, rig.level);
                    if (restore) {
                        rig.body.pack().setItem(1, new ItemStack(Items.BONE_MEAL));
                    }
                    else rig.level.setBlock(rig.center.above(), Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_ALL);
                    rig.presence.refresh(rig.level.getServer());
                    var submitted = new java.util.ArrayList<Node>();
                    var withdrawn = new java.util.ArrayList<UUID>();
                    var colony = (io.github.izakyl.folkways.core.colony.internal.ColonyWorks) rig.colony;
                    colony.listen(rig.level.dimension(), new io.github.izakyl.folkways.core.colony.api.WorkListener() {
                        public void submitted(net.minecraft.resources.ResourceLocation owner, io.github.izakyl.folkways.core.plan.api.Grown work) { submitted.addAll(work.nodes()); }
                        public void withdrawn(net.minecraft.resources.ResourceLocation owner, UUID node) { withdrawn.add(node); }
                        public void offered() { }
                    });
                    var asking = new io.github.izakyl.folkways.core.colony.api.Asking(rig.colony, SeedPresence.ID, () -> { });
                    var offered = rig.presence.goals(rig.colony.view(rig.level));
                    Node source = offered.getFirst().nodes().getFirst();
                    asking.offer(Map.of(rig.level.dimension(), offered));
                    helper.assertValueEqual(submitted.size(), 1, "one grass operation is submitted through the real colony root contract");
                    Node original = submitted.getFirst();
                    helper.assertTrue(original.planned(rig.level).isEmpty(), "the original source takes its exclusive turn");
                    rig.body.moveTo(travellingFeet.getX() + 0.5, travellingFeet.getY(), travellingFeet.getZ() + 0.5);
                    helper.assertTrue(rig.colony.view(rig.level).residents().stream().anyMatch(resident -> resident.id().equals(rig.body.id())),
                        "the far resident remains present in the real loaded colony view");
                    for (int period = 0; period < 10; period++) {
                        rig.presence.refresh(rig.level.getServer());
                        var wanted = rig.presence.goals(rig.colony.view(rig.level));
                        helper.assertTrue(wanted.size() == 1 && wanted.getFirst().nodes().getFirst() == source
                                && source.id().equals(original.id()),
                            "the same adopted source stays wanted under its decorated root's id while its resident is still far away");
                        asking.offer(Map.of(rig.level.dimension(), wanted));
                    }
                    helper.assertTrue(withdrawn.isEmpty() && submitted.size() == 1, "repeated sweeps neither withdraw nor resubmit the active source");
                    helper.assertValueEqual(Goods.countIn(rig.body.pack(), Goods.specOf(Items.BONE_MEAL.getDefaultInstance())), restore ? 1L : 0L,
                        "travelling never consumes a future restoration's real bone meal");
                    // Clothing borrowing wraps the source in a WHEREVER root; the native action
                    // still executes at the original source's real offered work stance.
                    var feet = source.spec().stances().cells().iterator().next().cell();
                    rig.body.moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
                    rig.finish(original);
                    colony.ended(rig.level.dimension(), original.id(), Ending.DONE);
                    if (restore) {
                        helper.assertValueEqual(Goods.countIn(rig.body.pack(), Goods.specOf(Items.BONE_MEAL.getDefaultInstance())), 0L,
                            "one actual bone meal is spent only after arrival");
                        helper.assertTrue(rig.allowed.stream().anyMatch(cell -> rig.level.getBlockState(cell.above()).is(Blocks.SHORT_GRASS)),
                            "the retained original task performs the actual native growth");
                    } else helper.assertTrue(rig.level.getBlockState(rig.center.above()).isAir(), "the retained task removes the real original grass once");
                }
            }
            helper.succeed();
        } finally {
            if (forced) {
                level.setChunkForced(travellingChunk.x, travellingChunk.z, false);
            }
        }
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void disablingRestorationWithdrawsABookedGrassSourceAndPreservesItsBoneMeal(GameTestHelper helper) {
        try (Fixture rig = new Fixture(helper)) {
            UUID zone = rig.mark(true); rig.wearHat(); rig.body.pack().setItem(1, new ItemStack(Items.BONE_MEAL));
            rig.presence.refresh(rig.level.getServer()); Node old = rig.source();
            helper.assertTrue(old.planned(rig.level).isEmpty(), "the native restore task takes its exclusive turn");
            helper.assertTrue(ColonyFront.of(rig.colony).setDrawn(zone,
                ColonySettings.empty().with(SeedPresence.RESTORE_GRASS, new ColonySettings.Value.Flag(false))), "the player disables restoration on the real zone");
            rig.presence.refresh(rig.level.getServer());
            helper.assertTrue(rig.presence.goals(rig.colony.view(rig.level)).isEmpty() && old.refusal(rig.level).isPresent(),
                "the changed setting withdraws the active restore root instead of retaining unwanted work");
            helper.assertTrue(Commit.run(rig.level, old, rig.worker) instanceof Outcome.Failed, "old restoration cannot spend input after the setting changes");
            helper.assertValueEqual(Goods.countIn(rig.body.pack(), Goods.specOf(Items.BONE_MEAL.getDefaultInstance())), 1L,
                "the rejected native action returns its one actual bone meal");
            old.ended(rig.level, Ending.REVOKED);
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aBookedSourceLosingTaskBorrowingPermissionOrFarmingLicenceCannotSpendBoneMeal(GameTestHelper helper) {
        for (boolean revokeLicence : List.of(false, true)) {
            try (Fixture rig = new Fixture(helper)) {
                rig.mark(true); rig.wearHat(); rig.body.pack().setItem(1, new ItemStack(Items.BONE_MEAL));
                rig.presence.refresh(rig.level.getServer()); Node old = rig.source();
                helper.assertTrue(old.planned(rig.level).isEmpty(), "the real source is adopted before the resident changes");
                if (revokeLicence) {
                    var trade = rig.body.licences().trade(io.github.izakyl.folkways.vanilla.farming.FarmingContent.trade()).orElseThrow();
                    rig.body.licences().allow(trade, false);
                } else {
                    ColonyFront.of(rig.colony).setSetting(io.github.izakyl.folkways.vanilla.cookery.CookeryContent.ID, "wear_hat", new ColonySettings.Value.Flag(false));

                }
                // The global supplier stays true: execution must still recheck its own task permission.
                helper.assertTrue(rig.presence.goals(rig.colony.view(rig.level)).isEmpty(), "the ineligible worker's root is no longer wanted");
                helper.assertTrue(Commit.run(rig.level, old, rig.worker) instanceof Outcome.Failed, "the already adopted action rechecks its own actual worker");
                helper.assertValueEqual(Goods.countIn(rig.body.pack(), Goods.specOf(Items.BONE_MEAL.getDefaultInstance())), 1L,
                    "cancelling the worker leaves its one real bone meal unspent");
                helper.assertTrue(rig.allowed.stream().noneMatch(cell -> rig.level.getBlockState(cell.above()).is(Blocks.SHORT_GRASS)),
                    "no terrain changes after task borrowing or farming permission is withdrawn");
                old.ended(rig.level, Ending.REVOKED);
            }
        }
        helper.succeed();
    }

    private static final class Fixture implements AutoCloseable {
        final Worker worker;
        final ServerLevel level;
        final BlockPos center;
        final Set<BlockPos> allowed = new LinkedHashSet<>();
        final Colony colony;
        final ResidentEntity body;
        final SeedPresence presence;
        Fixture(GameTestHelper helper) {
            level = helper.getLevel();
            center = helper.absolutePos(new BlockPos(10, 1, 10));
            for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
                BlockPos at = center.offset(dx, 0, dz);
                level.setBlock(at.below(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(at, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(at.above(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                if (Math.abs(dx) <= 7 && Math.abs(dz) <= 7) {
                    allowed.add(at);
                }
            }
            colony = Colonies.mint(level.getServer());
            body = PersonBody.RESIDENT.get().create(level);
            body.setNoAi(true);
            body.setPos(center.getX() + 1.5, center.getY() + 1, center.getZ() + 0.5);
            level.addFreshEntity(body);
            colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
            body.joinColony(colony.id());
            colony.entered(body);
            SeedBudget budget = new SeedBudget(() -> new SeedBudget.Snapshot(List.of(new SeedBudget.Stock("real source pack",
                SeedBudget.Location.pack(body.id()), IntStream.range(0, body.pack().getContainerSize()).mapToObj(body.pack()::getItem).toList())),
                List.of(), List.of(), Map.of()), () -> Set.of(ModItems.TOMATO_SEED.get()));
            presence = new SeedPresence(colony, ignored -> budget, () -> true);
            worker = TestWorker.of(body).effects(Effects.NONE);
        }
        UUID mark(boolean restore) {
            return ColonyFront.of(colony).addZone(level, SeedPresence.GRASS, allowed,
                ColonySettings.empty().with(SeedPresence.RESTORE_GRASS, new ColonySettings.Value.Flag(restore))).orElseThrow().id();
        }
        void wearHat() {
            body.setItemSlot(EquipmentSlot.HEAD, body.pack().getItem(0).is(ModItems.STRAW_HAT.get())
                ? body.pack().removeItem(0, 1) : new ItemStack(ModItems.STRAW_HAT.get()));
            colony.inventoryFeedback().changedResident(body.id());
        }
        Node source() {
            return presence.goals(colony.view(level)).stream().flatMap(goal -> goal.nodes().stream())
                .filter(node -> node.worker().isPresent()).findFirst().orElseThrow();
        }
        Node restore() {
            NodeSpec spec = NodeSpec.of(UUID.randomUUID(), SeedPresence.ID, new WorkSite.AtBlock(WorldPos.of(level, center)),
                Stances.WHEREVER, Workload.Once.of(1)).needs(new Need(Goods.specOf(Items.BONE_MEAL.getDefaultInstance()), 1, true)).done();
            return new Node() {
                public NodeSpec spec() { return spec; }
                public Outcome commit(ServerLevel world, Worker who) { return GrassSources.restore(world, who, center, allowed); }
            };
        }
        void finish(Node node) {
            HoldingFixture holding = new HoldingFixture(level, node, worker).walking();
            for (int step = 0; step < 16; step++) {
                InventoryObservations.publish(colony, level);
                if (holding.finished()) {
                    node.released(level, worker, Ending.DONE);
                    node.ended(level, Ending.DONE);
                    return;
                }
                Outcome result = holding.step();
                if (!(result instanceof Outcome.Done done)) {
                    throw new AssertionError("the adopted source holding makes progress: " + result);
                }
                for (ItemStack made : done.made()) {
                    if (!io.github.izakyl.folkways.core.item.api.Containers.insert(body.pack(), made).isEmpty()) {
                        throw new AssertionError("native seed output fits real cargo");
                    }
                }
            }
            Outcome result = Commit.run(level, node, worker);
            if (!(result instanceof Outcome.Done done)) {
                throw new AssertionError("the original adopted source commits after arrival: " + result);
            }
            for (ItemStack made : done.made()) {
                if (!io.github.izakyl.folkways.core.item.api.Containers.insert(body.pack(), made).isEmpty()) {
                    throw new AssertionError("native seed output fits real cargo");
                }
            }
            node.released(level, worker, Ending.DONE);
            node.ended(level, Ending.DONE);
        }
        public void close() { presence.closed(Closing.SHUTDOWN); body.discard(); colony.raze(); }
    }
}
