package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.api.Construction;
import io.github.izakyl.folkways.core.build.api.Construction.Stage;
import io.github.izakyl.folkways.core.build.api.Construction.Status;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ConstructionGameTests {

    private static final ResourceLocation STATION = ResourceLocation.parse("folkways_core:blueprint/post_undo");
    private static final ResourceLocation HOUSE = ResourceLocation.parse("folkways_core:test/print_house");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ConstructionGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void commissionsLibraryDrawingsWithoutPlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var anchor = helper.absolutePos(new BlockPos(1, 1, 1));
        var from = anchor.offset(3, 0, 3);
        var station = Construction.commission(colony, level, new Construction.Blueprint(STATION, anchor));
        var house = Construction.commission(colony, level, new Construction.Pattern(HOUSE,
            new Hint.Zone(from, from.east().south()), Direction.NORTH));
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> station.isDone() && house.isDone(),
            "both orders filed")).thenExecute(() -> {
                try {
                    var source = Commissioning.source().orElseThrow();
                    for (var order : java.util.List.of(station.join(), house.join())) {
                        helper.assertValueEqual(order.status(), Status.COMMISSIONED, "work filed");
                        helper.assertTrue(source.orders(colony).stream().anyMatch(entry ->
                            entry.id().equals(order.id().orElseThrow())), "returned order is listed");
                    }
                    helper.assertTrue(level.isEmptyBlock(anchor) && level.isEmptyBlock(from), "builders still needed");
                    helper.assertTrue(Buildings.all(colony).isEmpty(), "no premature completion");
                    var id = station.join().id().orElseThrow();
                    var pending = Construction.lookup(colony, id);
                    helper.assertValueEqual(pending.stage(), Stage.PENDING, "order still pending");
                    helper.assertValueEqual(pending.progress(), source.orders(colony).stream()
                        .filter(entry -> entry.id().equals(id)).findFirst().orElseThrow().progress(), "same tally");
                    var cancelled = Construction.completion(colony, id);
                    Construction.completion(colony, id).cancel(false);
                    helper.assertFalse(cancelled.isDone(), "filing does not signal completion");
                    helper.assertTrue(source.cancel(colony, id), "cancel through the order list");
                    helper.assertTrue(cancelled.isDone(), "cancellation reported to the extension");
                    helper.assertValueEqual(cancelled.join().stage(), Stage.CANCELLED, "order cancelled");
                    helper.assertFalse(Construction.cancel(colony, id), "already cancelled");
                    helper.assertTrue(Construction.cancel(colony, house.join().id().orElseThrow()),
                        "an extension can also cancel an order");
                } finally {
                    colony.raze();
                }
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void followsPatternOrderThroughCompletion(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var from = helper.absolutePos(new BlockPos(2, 1, 2));
        var drawing = new Construction.Pattern(HOUSE, new Hint.Zone(from, from.east().south()), Direction.EAST);
        var filed = Construction.commission(colony, level, drawing);
        var completed = filed.thenCompose(order -> Construction.completion(colony, order.id().orElseThrow()));
        var raised = filed.thenCompose(order -> Construction.raise(colony, level, drawing));
        AsyncWait.succeedWhen(helper, CompletableFuture.allOf(raised, completed), () -> {
            var id = filed.join().id().orElseThrow();
            helper.assertValueEqual(raised.join().id().orElseThrow(), id, "raise fulfills the same pattern order");
            helper.assertValueEqual(completed.join().id(), id, "completion names the original order");
            helper.assertValueEqual(completed.join().stage(), Stage.BUILT, "building recorded");
            helper.assertValueEqual(Construction.lookup(colony, id), completed.join(), "the same id finds the building");
            helper.assertFalse(Construction.cancel(colony, id), "cannot cancel finished work");
            helper.assertValueEqual(Buildings.all(colony).size(), 1, "only one building");
        }, colony::raze);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void raisesLibraryDrawingsWithoutPlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var anchor = helper.absolutePos(new BlockPos(1, 1, 1));
        var from = anchor.offset(3, 0, 3);
        var station = Construction.raise(colony, level, new Construction.Blueprint(STATION, anchor,
            Rotation.CLOCKWISE_90, Mirror.NONE, false, "Station", false));
        var house = station.thenCompose(done -> Construction.raise(colony, level,
            new Construction.Pattern(HOUSE, new Hint.Zone(from, from.east().south()), Direction.NORTH)));
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, house::isDone, "both drawings raised"))
            .thenExecute(() -> {
                try {
                    helper.assertValueEqual(station.join().status(), Status.RAISED, "station raised");
                    helper.assertValueEqual(house.join().status(), Status.RAISED, "house raised");
                    var building = Buildings.all(colony).stream()
                        .filter(record -> record.id().equals(station.join().id().orElseThrow())).findFirst().orElseThrow();
                    helper.assertValueEqual(building.name(), "Station", "requested name");
                    helper.assertValueEqual(building.facing(), Direction.EAST, "rotated");
                    helper.assertValueEqual(building.ledger().size(), 2, "blueprint script ran");
                    helper.assertValueEqual(Construction.lookup(colony, building.id()).stage(), Stage.BUILT,
                        "raising a fresh drawing immediately records a building");
                    helper.assertTrue(level.getBlockState(from).is(Blocks.BRICKS), "pattern printed");
                    helper.assertTrue(Buildings.all(colony).stream().anyMatch(record ->
                        record.id().equals(house.join().id().orElseThrow())
                            && record.source().equals("pattern:" + HOUSE)), "recorded pattern source");
                } finally {
                    colony.raze();
                }
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void closesPendingSubscriptionsWithColony(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var anchor = helper.absolutePos(new BlockPos(1, 1, 1));
        var filed = Construction.commission(colony, level, new Construction.Blueprint(STATION, anchor));
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, filed::isDone, "order filed"))
            .thenExecute(() -> {
                var id = filed.join().id().orElseThrow();
                var completion = Construction.completion(colony, id);
                colony.raze();
                helper.assertTrue(completion.isDone(), "no waiting on a closed colony");
                helper.assertValueEqual(completion.join().stage(), Stage.UNAVAILABLE, "colony unavailable");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void refusesUnknownDrawingAndSettings(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            var anchor = helper.absolutePos(new BlockPos(1, 1, 1));
            var missing = Construction.raise(colony, level, new Construction.Blueprint(
                ResourceLocation.parse("folkways_core:blueprint/not_installed"), anchor));
            helper.assertValueEqual(missing.join().status(), Status.UNKNOWN_BLUEPRINT, "missing file");
            var settings = new CompoundTag();
            settings.putBoolean("not_a_setting", true);
            var invalid = Construction.commission(colony, level, new Construction.Pattern(HOUSE,
                new Hint.Zone(anchor, anchor.east().south()), Direction.NORTH, settings, "", true));
            helper.assertValueEqual(invalid.join().status(), Status.INVALID_SETTINGS, "unknown setting");
            helper.assertTrue(Commissioning.source().orElseThrow().orders(colony).isEmpty(), "no order filed");
            helper.assertTrue(Buildings.all(colony).isEmpty(), "no building raised");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }
}
