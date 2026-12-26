package io.github.izakyl.folkways.core.world.api;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.testing.Cleanup;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlockWatchGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(BlockWatchGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void exactCellsBatchAndReshape(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos a = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos b = a.east();
        List<List<BlockWatch.Change>> batches = new ArrayList<>();
        try (var watch = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(a)), Interests.ANY, batches::add)) {
            level.setBlock(b, Blocks.STONE.defaultBlockState(), 2);
            BlockWatch.flush(level.getServer());
            helper.assertTrue(batches.isEmpty(), "adjacent cell was not watched");
            level.setBlock(a, Blocks.STONE.defaultBlockState(), 2);
            level.setBlock(a, Blocks.DIRT.defaultBlockState(), 2);
            BlockWatch.flush(level.getServer());
            helper.assertValueEqual(batches.size(), 1, "one delivery");
            helper.assertValueEqual(batches.getFirst().size(), 2, "both changes");
            watch.reshape(BlockWatch.Shape.cells(List.of(b)));
            level.setBlock(a, Blocks.STONE.defaultBlockState(), 2);
            level.setBlock(b, Blocks.DIRT.defaultBlockState(), 2);
            BlockWatch.flush(level.getServer());
            helper.assertValueEqual(batches.size(), 2, "one further delivery");
            helper.assertValueEqual(batches.getLast().getFirst().cell(), b, "new shape");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void cropGrowthDoesNotNotifySolidWatch(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var wheat = Blocks.WHEAT.defaultBlockState();
        level.setBlock(at, wheat, 2);
        List<List<BlockWatch.Change>> crops = new ArrayList<>();
        List<List<BlockWatch.Change>> solid = new ArrayList<>();
        try (var crop = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(at)), Interests.CROP, crops::add);
                var wall = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(at)), Interests.SOLID, solid::add)) {
            level.setBlock(at, wheat.setValue(CropBlock.AGE, 3), 2);
            BlockWatch.flush(level.getServer());
            helper.assertTrue(solid.isEmpty(), "growth does not affect solidity");
            helper.assertValueEqual(crops.size(), 1, "crop watcher sees growth");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void reloadedChunkRebuildsWatchedShape(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var chunk = level.getChunkAt(at);
        List<List<BlockWatch.Change>> batches = new ArrayList<>();
        try (var watch = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(at)), Interests.ANY, batches::add)) {
            BlockWatch.unloaded(chunk);
            BlockWatch.loaded(level, chunk);
            BlockWatch.flush(level.getServer());
            helper.assertValueEqual(batches.size(), 1, "one rebuild notification");
            helper.assertValueEqual(batches.getFirst().size(), 2, "unload and load both notify");
            helper.assertValueEqual(batches.getFirst().getFirst().reason(), BlockWatch.Reason.UNLOADED, "unload");
            helper.assertValueEqual(batches.getFirst().getLast().reason(), BlockWatch.Reason.LOADED, "load");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void directSectionWrite(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var chunk = level.getChunkAt(at);
        var section = chunk.getSection(chunk.getSectionIndex(at.getY()));
        var original = level.getBlockState(at);
        List<BlockWatch.Change> changes = new ArrayList<>();
        try (var watch = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(at)), Interests.ANY, changes::addAll)) {
            section.setBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15, Blocks.RAIL.defaultBlockState());
            level.setBlock(at, Blocks.RAIL.defaultBlockState(), 2);
            BlockWatch.flush(level.getServer());
            helper.assertValueEqual(changes.size(), 1, "one real section replacement");
            helper.assertValueEqual(changes.getFirst().before(), original, "original state");
            helper.assertTrue(changes.getFirst().after().is(Blocks.RAIL), "directly written rail");
        } finally {
            section.setBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15, original);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void nestedRemovalWritesInOrder(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos head = base.east();
        level.setBlock(base, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.EXTENDED, true)
            .setValue(PistonBaseBlock.FACING, Direction.EAST), 2);
        level.setBlock(head, Blocks.PISTON_HEAD.defaultBlockState().setValue(PistonHeadBlock.FACING, Direction.EAST), 2);
        List<BlockWatch.Change> deferred = new ArrayList<>();
        List<BlockWatch.Change> immediate = new ArrayList<>();
        var shape = BlockWatch.Shape.cells(List.of(base, head));
        try (var batch = BlockWatch.watch(level, shape, Interests.ANY, deferred::addAll);
                var now = BlockWatch.immediate(level, shape, Interests.ANY, immediate::addAll)) {
            level.setBlock(head, Blocks.AIR.defaultBlockState(), 2);
            BlockWatch.flush(level.getServer());
            helper.assertValueEqual(deferred.size(), 2, "head removal and nested base destruction");
            helper.assertValueEqual(deferred.getFirst().cell(), head, "outer replacement first");
            helper.assertValueEqual(deferred.getLast().cell(), base, "nested replacement second");
            helper.assertValueEqual(immediate, deferred, "immediate and deferred order agree");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void coverageSequenceBoundaries(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos a = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos b = a.east();
        var both = BlockWatch.Shape.cells(List.of(a, b));
        List<BlockWatch.Change> first = new ArrayList<>();
        List<BlockWatch.Change> reshaped = new ArrayList<>();
        List<BlockWatch.Change> late = new ArrayList<>();
        try (var original = BlockWatch.watch(level, both, Interests.ANY, first::addAll);
                var expanding = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(a)), Interests.ANY,
                    reshaped::addAll)) {
            level.setBlock(a, Blocks.STONE.defaultBlockState(), 2);
            level.setBlock(b, Blocks.STONE.defaultBlockState(), 2);
            expanding.reshape(both);
            try (var newest = BlockWatch.watch(level, both, Interests.ANY, late::addAll)) {
                level.setBlock(b, Blocks.DIRT.defaultBlockState(), 2);
                BlockWatch.flush(level.getServer());
                helper.assertValueEqual(first.size(), 3, "original coverage receives all writes");
                helper.assertValueEqual(reshaped, List.of(first.getFirst(), first.getLast()), "only retained history");
                helper.assertValueEqual(late, List.of(first.getLast()), "late subscriber sees only later write");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void closeInsideImmediateCallback(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var shape = BlockWatch.Shape.cells(List.of(at));
        BlockWatch.Handle[] handles = new BlockWatch.Handle[2];
        List<BlockWatch.Change> remaining = new ArrayList<>();
        List<BlockWatch.Change> skipped = new ArrayList<>();
        handles[0] = BlockWatch.immediate(level, shape, Interests.ANY, changes -> {
            handles[0].close();
            handles[1].close();
        });
        handles[1] = BlockWatch.immediate(level, shape, Interests.ANY, skipped::addAll);
        try (var survivor = BlockWatch.immediate(level, shape, Interests.ANY, remaining::addAll)) {
            level.setBlock(at, Blocks.STONE.defaultBlockState(), 2);
            level.setBlock(at, Blocks.DIRT.defaultBlockState(), 2);
            helper.assertTrue(skipped.isEmpty(), "closed listener is skipped");
            helper.assertValueEqual(remaining.size(), 2, "surviving listener sees both changes");
        } finally {
            handles[0].close();
            handles[1].close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void immediateLifecycleAndTagReload(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var chunk = level.getChunkAt(at);
        var shape = BlockWatch.Shape.cells(List.of(at));
        List<BlockWatch.Change> immediate = new ArrayList<>();
        List<BlockWatch.Change> deferred = new ArrayList<>();
        try (var now = BlockWatch.immediate(level, shape, Interests.ANY, immediate::addAll);
                var batch = BlockWatch.watch(level, shape, Interests.ANY, deferred::addAll)) {
            BlockWatch.unloaded(chunk);
            try {
                helper.assertValueEqual(immediate.getFirst().reason(), BlockWatch.Reason.UNLOADED, "immediate unload");
                helper.assertValueEqual(immediate.getFirst().section(), SectionPos.of(at), "unloaded section");
                helper.assertTrue(deferred.isEmpty(), "deferred unload waits for flush");
            } finally {
                BlockWatch.loaded(level, chunk);
            }
            helper.assertValueEqual(immediate.getLast().reason(), BlockWatch.Reason.LOADED, "immediate load");
            var server = level.getServer();
            server.reloadResources(server.getPackRepository().getSelectedIds()).join();
            helper.assertValueEqual(immediate.getLast().reason(), BlockWatch.Reason.RELOAD, "immediate tag rebuild");
            BlockWatch.flush(level.getServer());
            helper.assertValueEqual(deferred, immediate, "deferred lifecycle and reload order");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void dynamicCollisionIsNotElided(GameTestHelper helper) {
        var before = Blocks.MOVING_PISTON.defaultBlockState().setValue(MovingPistonBlock.FACING, Direction.EAST);
        var after = before.setValue(MovingPistonBlock.FACING, Direction.WEST);
        helper.assertTrue((Interests.change(before, after) & Interests.SOLID) != 0,
            "empty-world collision of a moving piston cannot prove equal geometry");
        var water = Blocks.WATER.defaultBlockState();
        helper.assertTrue((Interests.change(water, water.setValue(LiquidBlock.LEVEL, 1)) & Interests.PASSABLE) != 0,
            "fluid collision depends on the crossing entity even without the dynamic shape flag");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void acceptedPlayerPlacementWithInterest(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var interest = ChangeCauses.interest(level, java.util.Set.of(at, at.east()));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var snapshot = BlockSnapshot.create(level.dimension(), level, at);
        level.setBlock(at, Blocks.STONE.defaultBlockState(), 2);
        var event = new BlockEvent.EntityPlaceEvent(snapshot, Blocks.DIRT.defaultBlockState(), player);
        NeoForge.EVENT_BUS.post(event);
        helper.assertTrue(ChangeCauses.observed(level, at), "event supplies the already completed write");
        helper.assertValueEqual(ChangeCauses.cause(level, at), ChangeCauses.Cause.PLAYER, "accepted placement");
        BlockPos other = at.east();
        var rollback = BlockSnapshot.create(level.dimension(), level, other);
        level.setBlock(other, Blocks.STONE.defaultBlockState(), 2);
        var canceled = new BlockEvent.EntityPlaceEvent(rollback, Blocks.DIRT.defaultBlockState(), player);
        NeoForge.EVENT_BUS.post(canceled);
        canceled.setCanceled(true);
        rollback.restoreToLocation(level, other, 2);
        List<BlockPos> accepted = new ArrayList<>();
        var stop = ChangeCauses.listen((world, cell, cause) -> {
            if (world == level && cause == ChangeCauses.Cause.PLAYER) {
                accepted.add(cell);
            }
        });
        try {
            helper.assertTrue(ChangeCauses.cause(level, other) != ChangeCauses.Cause.PLAYER,
                "cancelled placement is not accepted");
            ChangeCauses.reconcile(level.getServer());
            helper.assertTrue(accepted.contains(at), "reconciliation delivers the accepted placement");
            helper.assertTrue(!accepted.contains(other), "reconciliation does not deliver a cancelled placement");
        } finally {
            stop.run();
            interest.run();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void immediateOnlyWritesDoNotAppend(GameTestHelper helper) {
        var level = helper.getLevel();
        ChunkPos origin = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        BlockPos at = new ChunkPos(origin.x + 8, origin.z).getBlockAt(8, level.getMaxBuildHeight() - 2, 8);
        var chunk = level.getChunkAt(at);
        while (((BlockWatch.Attachment) chunk.getSection(chunk.getSectionIndex(at.getY()))).folkways$watch() != null) {
            at = at.offset(16, 0, 0);
            chunk = level.getChunkAt(at);
        }
        var previous = chunk.getBlockState(at);
        List<BlockWatch.Change> immediate = new ArrayList<>();
        try (var now = BlockWatch.immediate(level, BlockWatch.Shape.cells(List.of(at)), Interests.ANY, immediate::addAll);
                var other = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(at.east())), Interests.ANY,
                    changes -> { })) {
            long before = BlockWatch.logAppends();
            chunk.setBlockState(at, Blocks.STONE.defaultBlockState(), false);
            chunk.setBlockState(at, Blocks.DIRT.defaultBlockState(), false);
            helper.assertValueEqual(BlockWatch.logAppends(), before, "no deferred coverage at the written cell");
            helper.assertValueEqual(immediate.size(), 2, "both writes dispatched immediately");
        } finally {
            chunk.setBlockState(at, previous, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void firstWriteDuringChunkLoad(GameTestHelper helper) {
        var level = helper.getLevel();
        ChunkPos origin = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        // A chunk on its way out is not there now either, yet comes back without loading again. So the next one is tried
        // until one loads.
        int x = origin.x + 8;
        for (int tried = 0; tried < 16; tried++, x++) {
            while (((BlockWatch.ChunkLookup) level.getChunkSource()).folkways$heldChunk(ChunkPos.asLong(x, origin.z)) != null) {
                x++;
            }
            if (writtenWhileLoading(helper, new ChunkPos(x, origin.z))) {
                helper.succeed();
                return;
            }
        }
        helper.fail("no chunk loaded");
    }

    /** Whether the chunk loaded when asked for; its first write must then have been delivered. */
    private static boolean writtenWhileLoading(GameTestHelper helper, ChunkPos target) {
        var level = helper.getLevel();
        BlockPos at = target.getBlockAt(8, level.getMaxBuildHeight() - 2, 8);
        List<List<BlockWatch.Change>> batches = new ArrayList<>();
        boolean[] loaded = {false};
        Consumer<ChunkEvent.Load> firstWrite = event -> {
            if (event.getLevel() == level && event.getChunk() instanceof LevelChunk chunk
                    && chunk.getPos().equals(target)) {
                loaded[0] = true;
                var attachment = (BlockWatch.Attachment) chunk.getSection(chunk.getSectionIndex(at.getY()));
                helper.assertTrue(attachment.folkways$watch() != null, "watch attached before load event");
                chunk.setBlockState(at, Blocks.STONE.defaultBlockState(), false);
            }
        };
        try (var watch = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(at)), Interests.ANY, batches::add)) {
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, firstWrite);
            try {
                level.getChunk(target.x, target.z);
            } finally {
                NeoForge.EVENT_BUS.unregister(firstWrite);
            }
            BlockWatch.flush(level.getServer());
            helper.assertTrue(!loaded[0] || batches.stream().flatMap(List::stream).anyMatch(change ->
                !change.rebuild() && at.equals(change.cell()) && change.after().is(Blocks.STONE)),
                "first loading-time write was delivered");
        }
        return loaded[0];
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void watchTakenWhileChunkIsHeldBelowFull(GameTestHelper helper) {
        var level = helper.getLevel();
        ChunkPos origin = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        ChunkPos target = new ChunkPos(origin.x + 40, origin.z);
        // A forced chunk three away keeps the target in memory one level below FULL.
        level.setChunkForced(target.x + 3, target.z, true);
        Cleanup.on(helper, () -> level.setChunkForced(target.x + 3, target.z, false));
        watchesAfterLapse(helper, target, true);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void watchTakenWhileChunkAwaitsUnloading(GameTestHelper helper) {
        ChunkPos origin = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        watchesAfterLapse(helper, new ChunkPos(origin.x + 60, origin.z), false);
    }

    // Loads the target for a moment, watches it once it is no longer accessible, and writes to it on its return.
    private static void watchesAfterLapse(GameTestHelper helper, ChunkPos target, boolean held) {
        var level = helper.getLevel();
        LevelChunk loaded = level.getChunk(target.x, target.z);
        BlockPos at = target.getBlockAt(8, level.getMaxBuildHeight() - 2, 8);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(level.getChunkSource().getChunkNow(target.x, target.z) == null,
                "the chunk is no longer accessible"))
            .thenExecute(() -> {
                List<BlockWatch.Change> changes = new ArrayList<>();
                try (var watch = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(at)), Interests.ANY,
                        changes::addAll)) {
                    LevelChunk back = level.getChunk(target.x, target.z);
                    helper.assertTrue(!held || back == loaded, "the same chunk comes back without loading");
                    level.setBlock(at, Blocks.STONE.defaultBlockState(), 2);
                    BlockWatch.flush(level.getServer());
                    helper.assertTrue(changes.stream().anyMatch(change -> !change.rebuild() && at.equals(change.cell())),
                        "the write was delivered");
                }
            })
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unwatchedWritesDoNotLookUpOrAppend(GameTestHelper helper) {
        var level = helper.getLevel();
        // Other concurrently running GameTests can watch whole columns near the test structure.
        ChunkPos origin = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        BlockPos at = new ChunkPos(origin.x + 8, origin.z).getBlockAt(8, level.getMaxBuildHeight() - 2, 8);
        var chunk = level.getChunkAt(at);
        while (((BlockWatch.Attachment) chunk.getSection(chunk.getSectionIndex(at.getY()))).folkways$watch() != null) {
            at = at.offset(16, 0, 0);
            chunk = level.getChunkAt(at);
        }
        var previous = chunk.getBlockState(at);
        long before = BlockWatch.logAppends();
        long lookups = BlockWatch.lookupAttempts();
        try {
            for (int i = 0; i < 10_000; i++) {
                chunk.setBlockState(at, (i % 2 == 0 ? Blocks.STONE : Blocks.DIRT).defaultBlockState(), false);
            }
            helper.assertValueEqual(BlockWatch.logAppends(), before, "unwatched setter dispatch never appends");
            helper.assertValueEqual(BlockWatch.lookupAttempts(), lookups, "unwatched setter dispatch never looks up");
        } finally {
            chunk.setBlockState(at, previous, false);
        }
        helper.succeed();
    }
}
