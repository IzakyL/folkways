package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.ChoppingBoardBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.StockpotBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.colony.internal.ColonyWorks;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyScopes;
import io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities;
import io.github.izakyl.folkways.core.front.engine.colony.MemberToggle;
import io.github.izakyl.folkways.core.inventory.internal.InventoryObservations;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Produce;
import io.github.izakyl.folkways.core.plan.api.Refinement;
import io.github.izakyl.folkways.core.plan.api.Workshop;
import io.github.izakyl.folkways.core.runtime.HoldingFixture;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Hold;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.internal.Commit;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.compost.CompostContent;
import io.github.izakyl.folkways.vanilla.compost.CompostPresence;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class CookeryRegistrationGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(CookeryRegistrationGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void playerFacilityShelvesAndRestoresAKitchenPrefab(GameTestHelper helper) {
        try (Kitchen rig = new Kitchen(helper)) {
            rig.mark(rig.boardCell);
            rig.presence.refresh(rig.level.getServer());
            helper.assertValueEqual(rig.workshops().size(), 1, "the marked board publishes a workshop");
            helper.assertTrue(KitchenPrefab.at(rig.level, rig.boardCell).isPresent(), "the board is recognised");
            DefinedFacilities service = DefinedFacilities.of(rig.colony).orElseThrow();
            List<Integer> cell = List.of(rig.boardCell.getX(), rig.boardCell.getY(), rig.boardCell.getZ());
            String name = "Custom board";
            var preview = service.preview(name, Optional.of(Map.of("name", name, "extent",
                Map.of("elements", List.of(Map.of("space", Map.of("dimension", rig.level.dimension().location().toString()),
                    "min", cell, "max", cell))))));
            helper.assertTrue(preview.covered().size() == 1 && service.apply(preview).isEmpty(), "board covered");
            helper.assertTrue(KitchenPrefab.at(rig.level, rig.boardCell).isEmpty(), "the prefab is hidden");
            helper.assertTrue(rig.workshops().isEmpty(), "the old workshop was withdrawn");
            helper.assertTrue(service.apply(service.preview(name, Optional.empty())).isEmpty(), "facility deleted");
            helper.assertTrue(KitchenPrefab.at(rig.level, rig.boardCell).isPresent(), "the board is recognised again");
            helper.assertValueEqual(rig.workshops().size(), 1, "the marked board publishes again");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void realKitchenRegistrationMarksBlocksPublishesWorkshopsAndSuppliesItsPage(GameTestHelper helper) {
        try (Kitchen rig = new Kitchen(helper)) {
            helper.assertTrue(!Enrollments.kinds(rig.colony, CookeryContent.STATION).isEmpty(),
                "the actual front registers the kitchen holding kind");
            rig.mark(rig.boardCell);
            rig.mark(rig.potCell);
            rig.presence.refresh(rig.level.getServer());
            helper.assertTrue(rig.colony.view(rig.level).blocks(CookeryContent.STATION)
                .containsAll(List.of(rig.boardCell, rig.potCell)), "book marking uses the real kitchen delegation");
            helper.assertValueEqual(rig.workshops().size(), 2, "both real block types publish executable workshops");
            helper.assertTrue(!rig.options("raw_cut_small_meats", 3).isEmpty(),
                "the published board can expand a meat demand");
            helper.assertTrue(!rig.options("cooked_rice", 3).isEmpty(),
                "the published pot can expand a rice demand");
            for (BlockPos cell : List.of(rig.boardCell, rig.potCell)) {
                var station = rig.facilityAt(cell).orElseThrow();
                helper.assertTrue(Operations.all(rig.colony).stream().anyMatch(listed -> listed.id().equals(station.id())),
                    "the facility list includes each held station");
                helper.assertTrue(rig.statusAt(cell).stream().anyMatch(line -> line instanceof Line.Text text
                    && text.component().getContents() instanceof TranslatableContents),
                    "the station card keeps translated status components until the client");
            }
            var settings = Operations.find(rig.colony, ColonyScopes.id(CookeryContent.ID)).orElseThrow();
            helper.assertTrue(settings.parameters().keySet().containsAll(List.of("wear_hat", "wear_farmer_armor", "clothing")),
                "the kitchen's clothing controls are available in its settings");
            rig.mark(rig.boardCell);
            rig.mark(rig.potCell);
            rig.presence.refresh(rig.level.getServer());
            helper.assertTrue(rig.workshops().isEmpty(), "removing the last marked station withdraws old workshops");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void anEnclosedMarkedStationStaysVisibleWithAnUnreachableStatus(GameTestHelper helper) {
        try (Kitchen rig = new Kitchen(helper)) {
            rig.mark(rig.boardCell);
            for (BlockPos cell : BlockPos.betweenClosed(rig.boardCell.offset(-1, -1, -1), rig.boardCell.offset(1, 2, 1))) {
                if (!cell.equals(rig.boardCell)) {
                    rig.level.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
                }
            }
            rig.presence.refresh(rig.level.getServer());
            helper.assertTrue(rig.statusAt(rig.boardCell).contains(
                Line.text(Component.translatable("folkways.page.cookery.unreachable"))),
                "the held station card explains the missing work position");
            helper.assertTrue(rig.workshops().isEmpty(), "an unreachable kitchen cannot dispatch production");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unmarkingAnInvestedPotPreservesGoodsAndLetsANewColonyReuseIt(GameTestHelper helper) {
        releasedPotKeepsItsBatchAndCanJoinANewColony(helper, rig -> {
            rig.mark(rig.potCell);
            helper.assertTrue(rig.presence.goals(rig.colony.view(rig.level)).isEmpty(),
                "the removed kitchen has no recovery task");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void razingAColonyReleasesItsLoadedPotWithoutDestroyingTheBatch(GameTestHelper helper) {
        releasedPotKeepsItsBatchAndCanJoinANewColony(helper, rig -> rig.colony.raze());
    }

    private static void releasedPotKeepsItsBatchAndCanJoinANewColony(GameTestHelper helper, Consumer<Kitchen> release) {
        try (Kitchen rig = new Kitchen(helper)) {
            rig.mark(rig.potCell);
            rig.prepareRice();
            CompoundTag contents = nativeContents(rig.pot, rig.level);
            release.accept(rig);
            helper.assertTrue(contents.equals(nativeContents(rig.pot, rig.level)),
                "releasing the pot preserves invested food, soup, lid and progress");
            rig.emptyPot();
            Colony next = Colonies.mint(rig.level.getServer());
            try {
                helper.assertTrue(MemberToggle.toggleAt(rig.level, next, rig.potCell, rig.player).refusal().isEmpty(),
                    "a different colony can mark the manually emptied pot");
                CookeryPresence presence = next.service(CookeryContent.ID, CookeryPresence.class).orElseThrow();
                presence.refresh(rig.level.getServer());
                helper.assertTrue(((ColonyWorks) next).workshopsIn(rig.level.dimension()).stream()
                    .anyMatch(workshop -> !options(workshop, "cooked_rice", 3).isEmpty()),
                    "the prior owner's claim cannot lock the empty pot forever");
            } finally {
                next.raze();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void serverShutdownKeepsTheNativeBatchAndItsRecoveryOwnership(GameTestHelper helper) {
        try (Kitchen rig = new Kitchen(helper)) {
            rig.mark(rig.potCell);
            rig.prepareRice();
            CompoundTag before = rig.pot.saveCustomOnly(rig.level.registryAccess());
            rig.presence.closed(Closing.SHUTDOWN);
            helper.assertTrue(before.equals(rig.pot.saveCustomOnly(rig.level.registryAccess())),
                "shutdown does not discard the persisted ownership or native batch");
            CookeryPresence resumed = new CookeryPresence(rig.colony, rig.level.getServer());
            try {
                resumed.refresh(rig.level.getServer());
                helper.assertValueEqual(resumed.goals(rig.colony.view(rig.level)).size(), 1,
                    "a newly constructed presence recovers the same batch after shutdown");
            } finally {
                resumed.closed(Closing.RAZED);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unmarkingABoardPreservesTheIngredientAndDoesNotAdoptItOnRemark(GameTestHelper helper) {
        try (Kitchen rig = new Kitchen(helper)) {
            rig.mark(rig.boardCell);
            rig.put(new ItemStack(Items.CHICKEN));
            rig.put(ModItems.IRON_KITCHEN_KNIFE.get().getDefaultInstance());
            Node work = rig.plan("raw_cut_small_meats", 3);
            rig.firstPiece(work);
            ChoppingBoardBlockEntity board = (ChoppingBoardBlockEntity) rig.level.getBlockEntity(rig.boardCell);
            helper.assertTrue(board.getCurrentCutStack().is(Items.CHICKEN), "real production invested the chicken");
            CompoundTag contents = nativeContents(board, rig.level);
            rig.mark(rig.boardCell);
            helper.assertTrue(contents.equals(nativeContents(board, rig.level)), "unmarking preserves input and cut progress");
            rig.mark(rig.boardCell);
            rig.presence.refresh(rig.level.getServer());
            helper.assertTrue(rig.presence.goals(rig.colony.view(rig.level)).isEmpty(),
                "remarking cannot adopt the now unowned ingredient");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theRealBookRegistersANativeStovePointAndItsPresenceLightsItWithoutABlockEntity(GameTestHelper helper) {
        try (Kitchen rig = new Kitchen(helper)) {
            BlockPos cell = helper.absolutePos(new BlockPos(4, 1, 4)); WorldPos at = WorldPos.of(rig.level, cell);
            rig.level.setBlockAndUpdate(cell, ModBlocks.STOVE.get().defaultBlockState());
            helper.assertTrue(rig.level.getBlockEntity(cell) == null, "the native stove has no block entity before membership");
            rig.mark(cell);
            helper.assertTrue(Enrollments.delegation(CookeryContent.STOVE).orElseThrow().shape() instanceof Shape.Point,
                "native stoves use their own ledger-point delegation");
            helper.assertTrue(rig.colony.claimAt(at).filter(holding -> holding.owner().equals(CookeryContent.STOVE)
                && holding.what() instanceof Claimed.Point).isPresent(), "the actual book membership operation holds a real stove point");
            helper.assertTrue(rig.level.getBlockEntity(cell) == null, "book marking never fabricates a block entity");
            helper.assertTrue(rig.colony.view(rig.level).blocks(CookeryContent.STOVE).contains(cell), "the loaded point enters the real colony view");
            rig.presence.refresh(rig.level.getServer());
            helper.assertTrue(!rig.statusAt(cell).isEmpty(), "the marked native stove has a facility status line");
            var goals = rig.presence.goals(rig.colony.view(rig.level));
            helper.assertValueEqual(goals.size(), 1, "the actual marked stove exposes one cold-stove recovery task");
            Node light = goals.getFirst().nodes().getFirst();
            helper.assertTrue(light.planned(rig.level).isEmpty(), "the real recovery obtains its stove booking");
            rig.pack.setItem(0, new ItemStack(Items.FLINT_AND_STEEL));
            var feet = light.spec().stances().cells().iterator().next().cell();
            rig.body.moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
            helper.assertTrue(Commit.run(rig.level, light, rig.worker) instanceof Outcome.Done, "the actual registered point can light its native stove");
            helper.assertTrue(rig.level.getBlockState(cell).getValue(com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.StoveBlock.LIT),
                "the real recovery changes the native stove's LIT state");
            helper.assertValueEqual(rig.pack.getItem(0).getDamageValue(), 1, "the actual ignition costs one native durability use");
            light.ended(rig.level, Ending.DONE);
            ColonyData.find(rig.level.getServer(), rig.colony.id()).orElseThrow().reconcile(rig.level.getServer());
            helper.assertTrue(rig.colony.claimAt(at).isPresent(), "the lit-state change preserves native point membership");
            helper.assertTrue(rig.presence.goals(rig.colony.view(rig.level)).isEmpty(), "a lit registered stove needs no second ignition");
            rig.level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
            ColonyData.find(rig.level.getServer(), rig.colony.id()).orElseThrow().reconcile(rig.level.getServer());
            rig.presence.refresh(rig.level.getServer());
            helper.assertTrue(rig.colony.claimAt(at).isEmpty(), "removing the actual stove releases its ledger point");
            helper.assertTrue(rig.facilityAt(cell).isEmpty(), "removal leaves no held stove facility");
            rig.level.setBlockAndUpdate(cell, ModBlocks.STOVE.get().defaultBlockState());
            ColonyData.find(rig.level.getServer(), rig.colony.id()).orElseThrow().reconcile(rig.level.getServer());
            rig.presence.refresh(rig.level.getServer());
            helper.assertTrue(rig.colony.claimAt(at).isEmpty(), "a fresh stove does not inherit the claim");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theRealBookRegistersANativeComposterPointOutsideTheKitchenPage(GameTestHelper helper) {
        try (Kitchen rig = new Kitchen(helper)) {
            var compost = rig.colony.service(CompostContent.ID, CompostPresence.class).orElseThrow();
            BlockPos cell = helper.absolutePos(new BlockPos(4, 1, 4)); WorldPos at = WorldPos.of(rig.level, cell);
            rig.level.setBlockAndUpdate(cell, Blocks.COMPOSTER.defaultBlockState()); rig.mark(cell);
            helper.assertTrue(Enrollments.delegation(CompostContent.POINT).orElseThrow().shape() instanceof Shape.Point,
                "the actual front declares native composters as ledger points");
            helper.assertTrue(rig.colony.claimAt(at).filter(holding -> holding.owner().equals(CompostContent.POINT)
                && holding.what() instanceof Claimed.Point).isPresent(), "real book membership persists its distinct compost delegation");
            helper.assertTrue(rig.level.getBlockEntity(cell) == null, "the real native composter keeps no block entity");
            helper.assertTrue(rig.colony.view(rig.level).blocks(CompostContent.POINT).contains(cell), "the actual loaded point view reaches the kitchen service");
            compost.refresh(rig.level.getServer());
            var composter = rig.facilityAt(cell).orElseThrow();
            helper.assertTrue(rig.presence.lines(composter.view(), rig.colony.view(rig.level)).isEmpty(),
                "cookery contributes no status to the composter facility");
            helper.assertTrue(!Enrollments.kinds(rig.colony, CompostContent.POINT).isEmpty(),
                "compost registers its own holding kind");
            rig.level.setBlockAndUpdate(cell, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 8));
            InventoryObservations.publish(rig.colony, rig.level);
            helper.assertValueEqual(compost.goals(rig.colony.view(rig.level)).size(), 1, "the real marked point exposes its native ready-compost task");
            rig.mark(cell); compost.refresh(rig.level.getServer());
            helper.assertTrue(rig.colony.claimAt(at).isEmpty() && compost.goals(rig.colony.view(rig.level)).isEmpty(), "a second real book click unmarks and withdraws the native point");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unmarkingANativeComposterRejectsItsOldCollectionAndRemarkingRecoversOnlyOneBoneMeal(GameTestHelper helper) {
        try (Kitchen rig = new Kitchen(helper)) {
            var compost = rig.colony.service(CompostContent.ID, CompostPresence.class).orElseThrow();
            BlockPos cell = helper.absolutePos(new BlockPos(4, 1, 4));
            rig.level.setBlockAndUpdate(cell, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 8));
            rig.mark(cell); compost.refresh(rig.level.getServer());
            Node old = compost.goals(rig.colony.view(rig.level)).getFirst().nodes().getFirst();
            helper.assertTrue(old.planned(rig.level).isEmpty(), "the native collect action obtains the real kitchen turn");
            rig.mark(cell);
            helper.assertTrue(Commit.run(rig.level, old, rig.worker) instanceof Outcome.Failed, "unmarking withdraws the old point generation before any native mutation");
            old.ended(rig.level, Ending.REVOKED);
            helper.assertValueEqual(rig.level.getBlockState(cell).getValue(ComposterBlock.LEVEL), 8, "the original physical compost remains ready");
            rig.mark(cell); compost.refresh(rig.level.getServer());
            Node recovered = compost.goals(rig.colony.view(rig.level)).getFirst().nodes().getFirst();
            helper.assertTrue(recovered.planned(rig.level).isEmpty(), "remarked native contents obtain one new valid generation");
            var feet = recovered.spec().stances().cells().iterator().next().cell();
            rig.body.moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
            Outcome result = Commit.run(rig.level, recovered, rig.worker);
            helper.assertTrue(result instanceof Outcome.Done, "the new point executes real native compost extraction");
            var made = ((Outcome.Done) result).made();
            helper.assertValueEqual(made.stream().filter(stack -> stack.is(Items.BONE_MEAL)).mapToInt(ItemStack::getCount).sum(), 1,
                "only one actual native bone meal is delivered");
            helper.assertValueEqual(rig.level.getBlockState(cell).getValue(ComposterBlock.LEVEL), 0, "native extraction empties the same composter");
            recovered.ended(rig.level, Ending.DONE);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void nativeComposterPointsExcludeOtherColoniesAndRazeReleasesThemWithoutChangingCompost(GameTestHelper helper) {
        try (Kitchen rig = new Kitchen(helper)) {
            var compost = rig.colony.service(CompostContent.ID, CompostPresence.class).orElseThrow();
            BlockPos cell = helper.absolutePos(new BlockPos(4, 1, 4)); WorldPos at = WorldPos.of(rig.level, cell);
            var nativeState = Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 6);
            rig.level.setBlockAndUpdate(cell, nativeState); rig.mark(cell);
            Colony next = Colonies.mint(rig.level.getServer());
            try {
                var original = rig.colony.claimAt(at).orElseThrow();
                helper.assertTrue(MemberToggle.toggleAt(rig.level, next, cell, rig.player).refusal()
                        .filter(notice -> notice.key().equals(MemberToggle.Refusal.ANOTHER_COLONY.translationKey())).isPresent(),
                    "a different colony's real book cannot steal an owned native point");
                helper.assertTrue(rig.colony.claimAt(at).filter(original::equals).isPresent()
                        && next.claimAt(at).isEmpty(), "the refusal preserves the same original point and creates no second owner");
                rig.colony.raze();
                helper.assertTrue(rig.level.getBlockState(cell).equals(nativeState), "raze does not change native compost progress or contents");
                helper.assertTrue(MemberToggle.toggleAt(rig.level, next, cell, rig.player).refusal().isEmpty(), "the released position can join another colony");
                helper.assertTrue(next.claimAt(at).filter(holding -> holding.what() instanceof Claimed.Point).isPresent(), "the next owner holds exactly one native point");
            } finally { next.raze(); }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void removingANativeComposterReconcilesItsRealPointAndWithdrawsTheKitchenRow(GameTestHelper helper) {
        try (Kitchen rig = new Kitchen(helper)) {
            BlockPos cell = helper.absolutePos(new BlockPos(4, 1, 4)); WorldPos at = WorldPos.of(rig.level, cell);
            var compost = rig.colony.service(CompostContent.ID, CompostPresence.class).orElseThrow();
            var ready = Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 8);
            rig.level.setBlockAndUpdate(cell, ready); rig.mark(cell);
            compost.refresh(rig.level.getServer());
            helper.assertValueEqual(compost.goals(rig.colony.view(rig.level)).size(), 1,
                "the native point has a collection task before removal");
            rig.level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
            ColonyData.find(rig.level.getServer(), rig.colony.id()).orElseThrow().reconcile(rig.level.getServer());
            rig.presence.refresh(rig.level.getServer());
            helper.assertTrue(rig.colony.claimAt(at).isEmpty(), "loaded native point validation releases a removed composter");
            helper.assertTrue(rig.facilityAt(cell).isEmpty(), "the facility list does not retain a ghost native point");
            compost.refresh(rig.level.getServer());
            helper.assertTrue(compost.goals(rig.colony.view(rig.level)).isEmpty(),
                "the released point has no collection task");
            rig.level.setBlockAndUpdate(cell, ready);
            ColonyData.find(rig.level.getServer(), rig.colony.id()).orElseThrow().reconcile(rig.level.getServer());
            compost.refresh(rig.level.getServer());
            helper.assertTrue(rig.colony.claimAt(at).isEmpty() && compost.goals(rig.colony.view(rig.level)).isEmpty(),
                "replacing the composter does not inherit the point or its collection task");
        }
        helper.succeed();
    }

    private static CompoundTag nativeContents(BlockEntity entity, ServerLevel level) {
        CompoundTag contents = entity.saveCustomOnly(level.registryAccess());
        contents.remove("NeoForgeData");
        contents.remove("neoforge:attachments");
        return contents;
    }

    private static List<Refinement.Change> options(Workshop workshop, String product, int count) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(
            ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", product)));
        Produce demand = Produce.of(CookeryContent.ID, workshop.site(), Goods.specOf(stack), count, Produce.UNBOUNDED);
        return workshop.options(demand, Grown.of(demand));
    }

    private static final class Kitchen implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos boardCell;
        final BlockPos potCell;
        final Colony colony;
        final CookeryPresence presence;
        final FakePlayer player;
        final ResidentEntity body;
        final StockpotBlockEntity pot;
        final Container pack;
        final Container sharedTools;
        final List<Hold> holds = new ArrayList<>();
        final Worker worker;

        Kitchen(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            boardCell = helper.absolutePos(new BlockPos(2, 1, 2));
            potCell = helper.absolutePos(new BlockPos(4, 2, 2));
            for (BlockPos cell : BlockPos.betweenClosed(helper.absolutePos(BlockPos.ZERO),
                    helper.absolutePos(new BlockPos(6, 0, 6)))) level.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(boardCell, ModBlocks.CHOPPING_BOARD.get().defaultBlockState());
            level.setBlockAndUpdate(potCell.below(), Blocks.CAMPFIRE.defaultBlockState());
            level.setBlockAndUpdate(potCell, ModBlocks.STOCKPOT.get().defaultBlockState());
            pot = (StockpotBlockEntity) level.getBlockEntity(potCell);
            player = FakePlayerFactory.getMinecraft(level);
            colony = Colonies.mint(level.getServer());
            presence = colony.service(CookeryContent.ID, CookeryPresence.class).orElseThrow();
            BlockPos toolsCell = helper.absolutePos(new BlockPos(1, 1, 5));
            level.setBlockAndUpdate(toolsCell, Blocks.CHEST.defaultBlockState());
            sharedTools = Containers.at(level, toolsCell).orElseThrow();
            colony.stores(CookeryContent.ID, level.dimension(), List.of(WorldPos.of(level, toolsCell)));
            body = PersonBody.RESIDENT.get().create(level);
            body.setNoAi(true);
            body.moveTo(potCell.getX() - 0.5, potCell.getY() - 1, potCell.getZ() + 1.5, 0, 0);
            level.addFreshEntity(body);
            colony.hold(PersonBody.ID, Claimed.Entity.of(body)).orElseThrow();
            pack = body.pack();
            worker = TestWorker.of(body).pack(pack).heldFromPack();
        }

        Optional<HeldFacilities.Held> facilityAt(BlockPos cell) {
            return colony.claimAt(WorldPos.of(level, cell)).flatMap(hold -> HeldFacilities.find(colony, hold.id()));
        }

        List<Line> statusAt(BlockPos cell) {
            return facilityAt(cell).orElseThrow().lines(level, Map.of());
        }

        void mark(BlockPos cell) {
            helper.assertTrue(MemberToggle.toggleAt(level, colony, cell, player).refusal().isEmpty(),
                "the actual book membership operation succeeds");
        }

        List<Workshop> workshops() {
            return ((ColonyWorks) colony).workshopsIn(level.dimension()).stream()
                .filter(workshop -> workshop.id().equals(CookeryContent.ID)).toList();
        }

        List<Refinement.Change> options(String product, int count) {
            return workshops().stream().flatMap(workshop -> CookeryRegistrationGameTests.options(workshop, product, count).stream()).toList();
        }

        Node plan(String product, int count) {
            InventoryObservations.publish(colony, level);
            presence.refresh(level.getServer());
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", product)));
            Refinement.Change change = options(product, count).stream()
                .filter(option -> option.replacement().nodes().stream().anyMatch(node -> node.spec().gives().stream()
                    .anyMatch(amount -> amount.count() == count && Goods.matches(stack, amount.spec()))))
                .findFirst().orElseThrow();
            change.holds().forEach(hold -> {
                helper.assertTrue(hold.take().isEmpty(), "published production obtains its real kitchen booking");
                holds.add(hold);
            });
            Node work = change.replacement().nodes().getFirst();
            helper.assertTrue(work.planned(level).isEmpty(), "production adopts the planned workshop");
            return work;
        }

        void firstPiece(Node work) {
            HoldingFixture holding = new HoldingFixture(level, work, worker).walking();
            for (int step = 0; step < 8; step++) {
                InventoryObservations.publish(colony, level);
                Outcome outcome = holding.step();
                helper.assertTrue(outcome instanceof Outcome.Done, "the real production holding commits: " + outcome);
                ((Outcome.Done) outcome).made().forEach(this::put);
                if (level.getBlockEntity(boardCell) instanceof ChoppingBoardBlockEntity board
                    && !board.getCurrentCutStack().isEmpty() || !pot.isEmpty()) {
                    return;
                }
            }
            throw new AssertionError("production never reached its actual food loading action");
        }

        void prepareRice() {
            put(new ItemStack(ModItems.RICE_SEED.get(), 3));
            put(new ItemStack(Items.WATER_BUCKET));
            put(new ItemStack(Items.BOWL, 3));
            put(ModItems.STOCKPOT_LID.get().getDefaultInstance());
            firstPiece(plan("cooked_rice", 3));
            helper.assertTrue(!pot.isEmpty() && pot.hasLid(), "the published workshop invests a real pot batch");
        }

        void put(ItemStack stack) {
            Container into = stack.is(com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod.KITCHEN_KNIFE)
                ? sharedTools : pack;
            helper.assertTrue(Containers.insert(into, stack).isEmpty(), "fixture output fits in its physical store or pack");
        }

        void operate(ItemStack hand, Supplier<Boolean> action) {
            KitchenDelivery.Result result = KitchenDelivery.run(level, potCell, worker, hand, action);
            helper.assertTrue(result.success(), "the real manual pot interaction succeeds");
            result.outputs().forEach(this::put);
        }

        void emptyPot() {
            operate(ItemStack.EMPTY, () -> pot.onLitClick(level, body, ItemStack.EMPTY));
            while (!pot.isEmpty()) {
                operate(ItemStack.EMPTY, () -> pot.removeIngredient(level, body));
            }
            ItemStack bucket = Containers.extract(pack, stack -> stack.is(Items.BUCKET), 1);
            helper.assertTrue(!bucket.isEmpty(), "the batch returned its empty bucket");
            operate(bucket, () -> pot.removeSoupBase(level, body, bucket));
            helper.assertTrue(pot.isEmpty(), "the player can empty the preserved native contents");
        }

        @Override
        public void close() {
            holds.forEach(hold -> hold.release(Ending.DROPPED));
            colony.raze();
            body.discard();
        }
    }
}
