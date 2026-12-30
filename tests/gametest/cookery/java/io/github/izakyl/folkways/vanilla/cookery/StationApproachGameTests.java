package io.github.izakyl.folkways.vanilla.cookery;

import io.github.izakyl.folkways.vanilla.cookery.KitchenPrefab.Appliance;
import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.MillstoneBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.ChoppingBoardBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.Keepouts;
import io.github.izakyl.folkways.vanilla.cookery.millstone.MillstoneStation;
import io.github.izakyl.folkways.core.work.support.walk.ResidentNodeEvaluator;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class StationApproachGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) { event.register(StationApproachGameTests.class); }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void kitchenApplianceTopsAreNotFootings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos mill = helper.absolutePos(new BlockPos(4, 1, 4));
        for (BlockPos floor : BlockPos.betweenClosed(mill.offset(-4, -1, -4), mill.offset(4, -1, 4))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        for (var part : MillstoneBlock.PART.getPossibleValues()) {
            BlockPos cell = mill.offset(part.getPosX(), 0, part.getPosY());
            level.setBlockAndUpdate(cell, ModBlocks.MILLSTONE.get().defaultBlockState()
                .setValue(MillstoneBlock.PART, part));
            helper.assertTrue(level.getBlockState(cell).is(Footing.NO_FOOTING), "every millstone part has the footing tag");
            helper.assertFalse(Footing.withFeetAt(level, cell.above()), "millstone part is not a footing");
        }
        var stances = new MillstoneStation().stances(level, WorldPos.of(level, mill)).orElseThrow();
        helper.assertTrue(stances.cells().stream().anyMatch(feet ->
            feet.cell().getY() == mill.getY() && Footing.withFeetAt(level, feet.block(level))),
            "the millstone can still be worked from the surrounding ground");
        helper.assertTrue(stances.cells().stream().allMatch(feet ->
            Footing.withFeetAt(level, feet.block(level))), "a millstone work stance never lands on an appliance");

        BlockPos beside = mill.east(3);
        var walker = EntityType.VILLAGER.create(level);
        var region = new PathNavigationRegion(level, mill.offset(-4, -1, -4), mill.offset(4, 3, 4));
        var evaluator = new ResidentNodeEvaluator(beside);
        evaluator.prepare(region, walker);
        try {
            var context = new PathfindingContext(region, walker);
            helper.assertTrue(evaluator.getPathType(context, mill.getX(), mill.getY() + 1, mill.getZ())
                == PathType.OPEN, "the space above the millstone has no walkable support");
            helper.assertTrue(evaluator.getPathType(context, beside.getX(), beside.getY(), beside.getZ())
                == PathType.WALKABLE, "resident navigation can still approach on the ground");
        } finally {
            evaluator.done();
            walker.discard();
        }

        BlockPos appliance = mill.offset(3, 0, 0);
        for (var block : List.of(ModBlocks.CHOPPING_BOARD, ModBlocks.STOVE, ModBlocks.POT, ModBlocks.STOCKPOT,
                ModBlocks.STEAMER, ModBlocks.TEAPOT)) {
            level.setBlockAndUpdate(appliance, block.get().defaultBlockState());
            helper.assertTrue(level.getBlockState(appliance).is(Footing.NO_FOOTING), block.get() + " has the footing tag");
            helper.assertFalse(Keepouts.forbidden(level, appliance.above()), "appliances create no spatial keepout");
            helper.assertFalse(Footing.withFeetAt(level, appliance.above()), block.get() + " top is not a footing");
            helper.assertTrue(Footing.withFeetAt(level, appliance.east()), "adjacent ground remains walkable");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void approachReusesEmptyResultsUntilNearbyBlocksChange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WorldPos at = WorldPos.of(level, helper.absolutePos(new BlockPos(1, 1, 1)));
        int[] reads = {0};
        Appliance provider = new Appliance() {
            public boolean matches(BlockState state) { return true; }

            public Optional<Stances> stances(ServerLevel world, WorldPos position) {
                reads[0]++;
                return Optional.empty();
            }
        };
        try (StationApproach approach = new StationApproach(level, at, provider)) {
            approach.get();
            approach.get();
            helper.assertValueEqual(reads[0], 1, "unchanged empty approaches are reused");
            level.setBlockAndUpdate(at.block(level).east(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            BlockWatch.flush(level.getServer());
            approach.get();
            approach.get();
            helper.assertValueEqual(reads[0], 2, "a nearby block change invalidates the approach once");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void distantVerticalWritesDoNotInvalidateApproach(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WorldPos at = WorldPos.of(level, helper.absolutePos(new BlockPos(1, 1, 1)));
        int[] reads = {0};
        Appliance provider = new Appliance() {
            public boolean matches(BlockState state) { return true; }

            public Optional<Stances> stances(ServerLevel world, WorldPos position) {
                reads[0]++;
                return Optional.empty();
            }
        };
        try (StationApproach approach = new StationApproach(level, at, provider)) {
            approach.get();
            BlockPos far = at.block(level).above(30);
            level.setBlockAndUpdate(far, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            approach.get();
            helper.assertValueEqual(reads[0], 1, "a distant section does not invalidate local geometry");
            level.removeBlock(far, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void nativeBoardChangesInvalidateCachedOffers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cell = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(cell, ModBlocks.CHOPPING_BOARD.get().defaultBlockState());
        WorldPos at = WorldPos.of(level, cell);
        Appliance provider = KitchenStations.find(level.getBlockState(cell)).orElseThrow();
        Stances stances = Stances.at(level, cell.south());
        UUID key = UUID.randomUUID();
        UUID colony = UUID.randomUUID();
        KitchenBookings bookings = new KitchenBookings();
        try (StationApproach approach = new StationApproach(level, at, provider)) {
            approach.get();
            var first = approach.freeze(() -> provider.freeze(key, colony, level, at, stances, bookings, () -> { }));
            var again = approach.freeze(() -> {
                throw new AssertionError("unchanged native state rebuilt the offer");
            });
            helper.assertTrue(first.isPresent() && first == again, "unchanged board state reuses its offer");
            var board = (ChoppingBoardBlockEntity) level.getBlockEntity(cell);
            board.onPutItem(level, null, new ItemStack(Items.CHICKEN));
            var busy = approach.freeze(() -> provider.freeze(key, colony, level, at, stances, bookings, () -> { }));
            helper.assertTrue(busy.isEmpty(), "a native ingredient change removes the cached idle offer");
        }
        helper.succeed();
    }
}
