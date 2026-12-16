package io.github.izakyl.folkways.vanilla.supply;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import io.github.izakyl.folkways.core.resident.api.Doing;
import io.github.izakyl.folkways.core.resident.api.Doings;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Produce;
import io.github.izakyl.folkways.core.plan.internal.Crew;
import io.github.izakyl.folkways.core.plan.internal.PlanningFixture;
import io.github.izakyl.folkways.core.plan.internal.Stock;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.internal.Commit;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class SupplyGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) { event.register(SupplyGameTests.class); }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void updateTagsAndPacketsKeepConfigurationWithoutServerCounters(GameTestHelper helper) {
        try (Rig rig = new Rig(helper)) {
            rig.box.configure(false, List.of(ItemFilter.item(ResourceLocation.withDefaultNamespace("wheat"))));
            rig.box.generated(new ItemStack(Items.WHEAT, 7));
            var lookup = helper.getLevel().registryAccess();
            var tag = rig.box.getUpdateTag(lookup);
            helper.assertFalse(tag.contains("generated"), "real sync omits server accounting");
            for (boolean packet : List.of(false, true)) {
                var client = new SupplyBox(rig.cell, rig.box.getBlockState());
                if (packet) {
                    client.onDataPacket(null, rig.box.getUpdatePacket(), lookup);
                } else {
                    client.handleUpdateTag(tag, lookup);
                }
                helper.assertFalse(client.allItems(), "sync retains whitelist mode");
                helper.assertValueEqual(client.revision(), rig.box.revision(), "sync retains revision");
                helper.assertTrue(client.filters().equals(rig.box.filters()), "sync retains whitelist");
                helper.assertTrue(client.generated().isEmpty(), "client needs no server counters");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void partialCommandNbtPlacementUsesDefaults(GameTestHelper helper) {
        var level = helper.getLevel();
        var at = helper.absolutePos(new BlockPos(3, 1, 3));
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("id", "folkways_vanilla:supply_box");
        var input = new net.minecraft.commands.arguments.blocks.BlockInput(
            SupplyContent.BLOCK.get().defaultBlockState(), java.util.Set.of(), tag);
        helper.assertTrue(input.place(level, at, 3), "command placement succeeds");
        var box = (SupplyBox) level.getBlockEntity(at);
        helper.assertTrue(box.allItems(), "absent mode defaults to all");
        helper.assertValueEqual(box.revision(), 0L, "absent revision defaults to zero");
        helper.assertTrue(box.filters().isEmpty() && box.generated().isEmpty(), "absent collections default empty");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theBookListsOnlySourcesHeldByThisColony(GameTestHelper helper) {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        Colony other = Colonies.mint(level.getServer());
        BlockPos cell = helper.absolutePos(new BlockPos(3, 1, 3));
        WorldPos at = WorldPos.of(level, cell);
        try {
            helper.assertTrue(Operations.all(colony).stream().noneMatch(facility -> facility.facility().site().equals(at)),
                "a colony without a source has no facility at the site");
            level.setBlockAndUpdate(cell, SupplyContent.BLOCK.get().defaultBlockState());
            helper.assertTrue(Operations.all(colony).stream().noneMatch(facility -> facility.facility().site().equals(at)),
                "placing a real source alone does not admit it into the colony");
            var held = colony.hold(SupplyContent.SOURCE, new Claimed.Block(at)).orElseThrow();
            helper.assertTrue(Operations.all(colony).stream().anyMatch(facility -> facility.id().equals(held.id())),
                "the admitted source appears in the facilities list");
            var facility = Operations.find(colony, held.id()).orElseThrow().facility();
            helper.assertFalse(facility.lines(level, Map.of()).isEmpty(),
                "the supply box card shows its current mode");
            helper.assertTrue(Operations.find(other, held.id()).isEmpty(),
                "one colony's source is not a facility of another colony");
            colony.release(held.id(), ClaimRelease.LET_GO);
            helper.assertTrue(Operations.find(colony, held.id()).isEmpty(), "releasing the source removes its facility");
        } finally {
            colony.raze();
            other.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void allItemsSupplyOnlyFiniteRequestedGoodsAndNeverActsAsOutputStorage(GameTestHelper helper) {
        try (Rig rig = new Rig(helper)) {
            Node node = rig.offer(Items.STONE.getDefaultInstance(), 130);
            helper.assertValueEqual(node.spec().gives().getFirst().count(), 64L, "a withdrawal is bounded by the real stack size");
            var spec = node.spec();
            helper.assertValueEqual(spec.doing(), Doings.FETCHING, "work materials use the ordinary fetching status");
            var doing = Doing.open(spec.doing()).about(spec.about()).with(spec.wares());
            helper.assertValueEqual(io.github.izakyl.folkways.core.card.api.notice.Doings.said(
                doing.what(), doing.about()).key(), "folkways.doing.folkways_core.fetching.about",
                "the text card describes fetching the material, not taking personal supplies");
            helper.assertTrue(Sentence.of(doing).tokens().contains(
                Sentence.ware(ResourceLocation.withDefaultNamespace("stone"), 64)),
                "the pictorial card retains the material and its count");
            var unbounded = rig.options(Items.WATER_BUCKET.getDefaultInstance(), Long.MAX_VALUE);
            helper.assertTrue(unbounded.size() == 1 && unbounded.getFirst().replacement().nodes().size() == 1
                    && unbounded.getFirst().replacement().nodes().getFirst().spec().gives().getFirst().count() == 1L,
                "even an unbounded request offers one withdrawal of one carryable native stack");
            helper.assertTrue(Containers.at(helper.getLevel(), rig.cell).isEmpty(), "a source is not a fake inventory or an output store");
            helper.assertTrue(rig.colony.storesIn(helper.getLevel().dimension()).isEmpty(), "registering the source never adds it as storage");
            var done = (Outcome.Done) node.commit(helper.getLevel(), rig.worker);
            helper.assertValueEqual(done.made().getFirst().getCount(), 64, "exactly one finite physical stack is generated");
            helper.assertTrue(node.refusal(helper.getLevel()).isEmpty(),
                "a completed physical withdrawal must settle successfully without growing a duplicate replacement");
            helper.assertValueEqual(rig.box.generated().get("minecraft:stone"), 64L, "only goods actually generated are counted");
            helper.assertTrue(node.commit(helper.getLevel(), rig.worker) instanceof Outcome.Failed, "a completed withdrawal cannot replay and duplicate its stack");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void whitelistsAdmitItemsTagsAndQueriesWithoutSupplyingAnythingElse(GameTestHelper helper) {
        try (Rig rig = new Rig(helper)) {
            rig.box.configure(false, List.of(ItemFilter.item(ResourceLocation.withDefaultNamespace("wheat")),
                ItemFilter.tag(ResourceLocation.withDefaultNamespace("planks")), ItemFilter.query("minecraft:carrot").orElseThrow()));
            helper.assertTrue(rig.box.allows(Items.WHEAT) && rig.box.allows(Items.OAK_PLANKS) && rig.box.allows(Items.CARROT),
                "the actual whitelist supports items, tags and queries");
            helper.assertFalse(rig.box.allows(Items.BREAD), "intermediate and finished items outside a whitelist stay unavailable");
            helper.assertTrue(rig.options(Items.BREAD.getDefaultInstance(), 1).isEmpty(), "the planner receives no forbidden source offer");
            rig.box.configure(false, List.of());
            helper.assertTrue(rig.options(Items.WHEAT.getDefaultInstance(), 1).isEmpty(), "an empty whitelist supplies nothing");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void changingTheWhitelistInvalidatesAnAlreadyPlannedWithdrawal(GameTestHelper helper) {
        try (Rig rig = new Rig(helper)) {
            Node old = rig.offer(Items.WHEAT.getDefaultInstance(), 5);
            rig.box.configure(false, List.of(ItemFilter.item(ResourceLocation.withDefaultNamespace("carrot"))));
            helper.assertTrue(old.commit(helper.getLevel(), rig.worker) instanceof Outcome.Failed, "old all-items jobs cannot escape the revised whitelist");
            helper.assertTrue(rig.box.generated().isEmpty(), "refusing an obsolete job generates no goods");
            helper.assertTrue(rig.offer(Items.CARROT.getDefaultInstance(), 5).commit(helper.getLevel(), rig.worker) instanceof Outcome.Done,
                "a fresh allowed offer still works");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unmarkingTheSourceCancelsItsOutstandingMaterialOffer(GameTestHelper helper) {
        try (Rig rig = new Rig(helper)) {
            Node old = rig.offer(Items.WHEAT.getDefaultInstance(), 5);
            rig.colony.release(rig.colony.claimAt(rig.at).orElseThrow().id(), ClaimRelease.LET_GO);
            helper.assertTrue(old.commit(helper.getLevel(), rig.worker) instanceof Outcome.Failed, "an unmarked box cannot feed a stale job");
            helper.assertTrue(rig.box.generated().isEmpty(), "cancellation produces nothing");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void supplyCommitTrustsArrivalAndRequiresPackCapacity(GameTestHelper helper) {
        try (Rig rig = new Rig(helper)) {
            Node job = rig.offer(Items.WHEAT.getDefaultInstance(), 5);
            for (int i = 0; i < rig.worker.pack().getContainerSize(); i++) {
                rig.worker.pack().setItem(i, new ItemStack(Items.DIRT, 64));
            }
            helper.assertTrue(job.commit(helper.getLevel(), rig.worker) instanceof Outcome.Failed, "real pack capacity is checked before generation");
            helper.assertTrue(rig.box.generated().isEmpty(), "a full pack prevents supply generation");
            rig.worker.pack().clearContent();
            rig.resident.moveTo(rig.cell.offset(30, 0, 0).getCenter());
            helper.assertTrue(job.commit(helper.getLevel(), rig.worker) instanceof Outcome.Done,
                "a valid withdrawal trusts arrival");
            helper.assertValueEqual(rig.box.generated().get("minecraft:wheat"), 5L, "the source records the issued goods");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void nativeBlockEntityReloadKeepsItsRulesAndCountersAndRejectsOldJobs(GameTestHelper helper) {
        try (Rig rig = new Rig(helper)) {
            rig.box.configure(false, List.of(ItemFilter.item(ResourceLocation.withDefaultNamespace("wheat"))));
            rig.offer(Items.WHEAT.getDefaultInstance(), 7).commit(helper.getLevel(), rig.worker);
            Node old = rig.offer(Items.WHEAT.getDefaultInstance(), 1);
            var tag = rig.box.saveWithFullMetadata(helper.getLevel().registryAccess());
            var reloaded = new SupplyBox(rig.cell, SupplyContent.BLOCK.get().defaultBlockState());
            reloaded.loadWithComponents(tag, helper.getLevel().registryAccess());
            helper.getLevel().setBlockEntity(reloaded);
            helper.assertFalse(reloaded.allItems(), "native reload retains whitelist mode");
            helper.assertTrue(reloaded.allows(Items.WHEAT) && !reloaded.allows(Items.BREAD), "native reload retains actual whitelist rules");
            helper.assertValueEqual(reloaded.generated().get("minecraft:wheat"), 7L, "generation accounting survives reload");
            helper.assertTrue(old.commit(helper.getLevel(), rig.worker) instanceof Outcome.Failed, "jobs tied to the unloaded block entity cannot mint goods");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void onlyACreativePlayerInReachMayChangeTheBoxConfiguration(GameTestHelper helper) {
        try (Rig rig = new Rig(helper)) {
            var survival = helper.makeMockPlayer(GameType.SURVIVAL);
            survival.moveTo(rig.cell.getCenter());
            var packet = new SupplyNetwork.Configure(rig.cell, rig.box.revision(), false, List.of());
            helper.assertFalse(SupplyNetwork.configure(survival, packet), "survival players cannot change an infinite source");
            var creative = helper.makeMockPlayer(GameType.CREATIVE);
            creative.moveTo(rig.cell.getCenter());
            helper.assertTrue(SupplyNetwork.configure(creative, packet), "a nearby creative player can set an empty whitelist");
            helper.assertFalse(rig.box.allows(Items.WHEAT), "the accepted configuration has real server-side effect");
            helper.assertFalse(SupplyNetwork.configure(creative, packet), "a stale panel cannot overwrite a newer revision");
            creative.moveTo(rig.cell.offset(20, 0, 0).getCenter());
            helper.assertFalse(SupplyNetwork.configure(creative, new SupplyNetwork.Configure(rig.cell, rig.box.revision(), true, List.of())),
                "remote configuration is refused");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void oneCargoSlotCanProduceAndDeliverOneNativeWaterBucket(GameTestHelper helper) {
        try (Rig rig = new Rig(helper)) {
            var level = helper.getLevel();
            PlanningFixture fixture = new PlanningFixture(helper, 1);
            level.setBlockAndUpdate(fixture.target.cell().below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(fixture.target.cell(), Blocks.BARREL.defaultBlockState());
            Container target = Containers.at(level, fixture.target.cell()).orElseThrow();
            var shop = new SupplyWorkshop(UUID.randomUUID(), rig.colony, rig.at, rig.stances, rig.box, rig.box.revision());
            ItemSpec water = Goods.specOf(Items.WATER_BUCKET.getDefaultInstance());
            var delivery = new PlanningFixture.Owed(new WorkSite.AtBlock(fixture.target), Stances.at(fixture.target), water, 1);
            var situation = fixture.situation(new Stock(List.of(), Map.of(new Stash(fixture.target), target.getContainerSize())), List.of(shop));
            PlanningFixture.Rounds rounds = new PlanningFixture.Rounds();
            try {
                var solved = rounds.solve(situation, fixture.crew, delivery.goals(), List.of(), 0);
                var tour = solved.schedule().tours().get(fixture.worker.resident().id());
                helper.assertTrue(solved.diagnosis().shortfalls().isEmpty() && solved.schedule().unassigned().isEmpty(),
                    "a real source's single promised bucket is not counted again as an extra output slot");
                helper.assertTrue(tour != null && tour.nodes().size() == 2,
                    "the only final Delivery grows one real SupplyWorkshop withdrawal and its delivery through fromMaker");
                Node withdrawal = solved.weave().vertices().get(tour.nodes().getFirst()).node();
                helper.assertTrue(withdrawal.spec().owner().equals(SupplyContent.ID)
                        && withdrawal.spec().gives().equals(List.of(new io.github.izakyl.folkways.core.work.api.Amount(water, 1))),
                    "the scheduled producer is the real finite source, not prefilled stock or a test-made output");
                helper.assertTrue(rig.box.generated().isEmpty() && target.isEmpty() && fixture.worker.pack().isEmpty(),
                    "planning alone creates no water buckets");
                fixture.worker.body().moveTo(rig.cell.getX() + 1.5, rig.cell.getY(), rig.cell.getZ() + 0.5);
                long made = 0;
                long peak = 0;
                for (UUID id : tour.nodes()) {
                    Node node = solved.weave().vertices().get(id).node();
                    helper.assertTrue(node.planned(level).isEmpty(), "the actual scheduled step is admitted");
                    Outcome outcome = Commit.run(level, node, fixture.worker);
                    helper.assertTrue(outcome instanceof Outcome.Done, "the native source-to-barrel delivery actually commits");
                    for (ItemStack stack : ((Outcome.Done) outcome).made()) {
                        helper.assertTrue(stack.is(Items.WATER_BUCKET), "only the requested native material is created");
                        made += stack.getCount();
                        helper.assertTrue(Containers.insert(fixture.worker.pack(), stack).isEmpty(), "the physical one-slot pack holds the actual load");
                    }
                    peak = Math.max(peak, Goods.countIn(fixture.worker.pack(), water));
                    node.ended(level, Ending.DONE);
                }
                helper.assertTrue(made == 1 && peak == 1 && Goods.countIn(target, water) == 1
                        && fixture.worker.pack().isEmpty() && delivery.complete(),
                    "exactly one native bucket travels through one real pack slot into the final barrel");
                helper.assertValueEqual(rig.box.generated().get("minecraft:water_bucket"), 1L,
                    "the real source audit counts exactly one generated bucket");
            } finally { rounds.closed(); }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void anIndependentWithdrawalStillBudgetsItsOutputAndCannotRunInAFullPack(GameTestHelper helper) {
        for (boolean full : List.of(false, true)) {
            // Replacing a block with the same block preserves its native entity and generation audit.
            helper.getLevel().setBlockAndUpdate(helper.absolutePos(new BlockPos(3, 1, 3)), Blocks.AIR.defaultBlockState());
            try (Rig rig = new Rig(helper)) {
                PlanningFixture fixture = new PlanningFixture(helper, 1);
                Node withdrawal = rig.offer(Items.WATER_BUCKET.getDefaultInstance(), 1);
                var hand = fixture.crew.hands().getFirst();
                if (full) {
                    fixture.worker.pack().setItem(0, new ItemStack(Items.DIRT, 64));
                }
                Crew crew = full ? new Crew(List.of(new Crew.Hand(hand.who(), hand.at(), 0, 1, hand.pace(),
                    hand.licences(), hand.tools(), Optional.empty(), List.of(fixture.worker.pack().getItem(0).copy())))) : fixture.crew;
                PlanningFixture.Rounds rounds = new PlanningFixture.Rounds();
                try {
                    // There is no Delivery or external promised output to account for this standalone root.
                    var solved = rounds.solve(fixture.situation(new Stock(List.of(), Map.of()), List.of()), crew,
                        List.of(Grown.of(withdrawal)), List.of(), 0);
                    var tour = solved.schedule().tours().get(fixture.worker.resident().id());
                    helper.assertTrue(rig.box.generated().isEmpty(), "independent recovery planning does not generate items");
                    fixture.worker.body().moveTo(rig.cell.getX() + 1.5, rig.cell.getY(), rig.cell.getZ() + 0.5);
                    if (full) {
                        helper.assertTrue(tour == null || tour.nodes().isEmpty(),
                            "without an external promise the withdrawal still needs a free physical output slot");
                        helper.assertTrue(Commit.run(helper.getLevel(), withdrawal, fixture.worker) instanceof Outcome.Failed,
                            "an attempted native withdrawal also refuses the actually full pack");
                        helper.assertTrue(rig.box.generated().isEmpty() && fixture.worker.pack().getItem(0).is(Items.DIRT)
                                && fixture.worker.pack().getItem(0).getCount() == 64,
                            "a full pack causes neither minted goods nor loss of its original contents");
                    } else {
                        helper.assertTrue(tour != null && tour.nodes().equals(List.of(withdrawal.id())),
                            "a standalone withdrawal with one real free slot is scheduled normally");
                        helper.assertTrue(withdrawal.planned(helper.getLevel()).isEmpty(), "the standalone native withdrawal is admitted");
                        Outcome outcome = Commit.run(helper.getLevel(), withdrawal, fixture.worker);
                        helper.assertTrue(outcome instanceof Outcome.Done, "the unpromised root performs real native generation");
                        for (ItemStack stack : ((Outcome.Done) outcome).made()) {
                            helper.assertTrue(Containers.insert(fixture.worker.pack(), stack).isEmpty(), "the standalone output fits its one real slot");
                        }
                        withdrawal.ended(helper.getLevel(), Ending.DONE);
                        helper.assertTrue(Goods.countIn(fixture.worker.pack(), Goods.specOf(Items.WATER_BUCKET.getDefaultInstance())) == 1
                                && rig.box.generated().get("minecraft:water_bucket") == 1L,
                            "the standalone root keeps one actual generated bucket and no phantom second output");
                    }
                } finally { rounds.closed(); }
            }
        }
        helper.succeed();
    }

    private static final class Rig implements AutoCloseable {
        final Worker worker;
        final GameTestHelper helper;
        final Colony colony;
        final BlockPos cell;
        final WorldPos at;
        final SupplyBox box;
        final ResidentEntity resident;
        final Stances stances;
        Rig(GameTestHelper helper) {
            this.helper = helper;
            cell = helper.absolutePos(new BlockPos(3, 1, 3));
            at = WorldPos.of(helper.getLevel(), cell);
            for (BlockPos floor : BlockPos.betweenClosed(cell.offset(-3, -1, -3), cell.offset(3, -1, 3))) {
                helper.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            }
            helper.getLevel().setBlockAndUpdate(cell, SupplyContent.BLOCK.get().defaultBlockState());
            box = (SupplyBox) helper.getLevel().getBlockEntity(cell);
            colony = Colonies.mint(helper.getLevel().getServer());
            helper.assertTrue(colony.hold(SupplyContent.SOURCE, new Claimed.Block(at)).isPresent(), "the colony claims the real source");
            resident = PersonBody.RESIDENT.get().create(helper.getLevel());
            resident.moveTo(cell.getX() + 1.5, cell.getY(), cell.getZ() + 0.5);
            stances = Stances.of(helper.getLevel(), java.util.Set.of(cell.east())).orElseThrow();
            worker = TestWorker.of(resident);
        }
        List<io.github.izakyl.folkways.core.plan.api.Refinement.Change> options(ItemStack item, long count) {
            var shop = new SupplyWorkshop(UUID.randomUUID(), colony, at, stances, box, box.revision());
            Produce wanted = Produce.of(SupplyContent.ID, shop.site(), ItemSpec.of(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item.getItem())), count, Produce.UNBOUNDED);
            return shop.options(wanted, Grown.of(wanted));
        }
        Node offer(ItemStack item, long count) { return options(item, count).getFirst().replacement().nodes().getFirst(); }
        public void close() { resident.discard(); colony.raze(); }
    }
}
