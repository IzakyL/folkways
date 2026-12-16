package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BuildingRecordGameTests {
    private static final ResourceLocation PATTERN = ResourceLocation.fromNamespaceAndPath("folkways_core", "test/building");
    private static final String SOURCE = """
        def draw(site):
            return [part("base", site.zone, ["minecraft:cobblestone"], labels = ["floor"]),
                    part("column", site.zone.at(y = 1), ["minecraft:cobblestone"], labels = ["post"])]
        """;

    private static Set<BlockPos> floor(BlockPos anchor) {
        return Set.of(anchor, anchor.east(), anchor.south(), anchor.east().south());
    }

    private static Set<BlockPos> cells(BlockPos anchor) {
        var cells = new HashSet<>(floor(anchor));
        cells.addAll(floor(anchor.above()));
        return cells;
    }

    private static void assertMarks(GameTestHelper helper, Building record, BlockPos anchor) {
        helper.assertValueEqual(Set.copyOf(record.marks().cells().get("label:floor")), floor(anchor), "floor marks");
        helper.assertValueEqual(Set.copyOf(record.marks().cells().get("label:post")), floor(anchor.above()), "post marks");
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(BuildingRecordGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void demolitionAndStableBuildingList(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(at.east(), Blocks.STONE.defaultBlockState());
        var building = Buildings.completed(colony, new Building(java.util.UUID.randomUUID(), "test",
            new CompoundTag(), "Workshop", WorldPos.of(level, at), Direction.NORTH,
            java.util.List.of(at, at.east()), Marks.EMPTY, level.getGameTime()));
        try {
            Buildings.survey(colony, level.getServer());
            helper.assertTrue(Buildings.all(colony) == Buildings.all(colony), "unchanged records share their list");
            level.removeBlock(at, false);
            io.github.izakyl.folkways.core.world.api.BlockWatch.flush(level.getServer());
            Buildings.survey(colony, level.getServer());
            helper.assertTrue(Buildings.exists(colony, building.id()), "a partly standing building remains");
            level.removeBlock(at.east(), false);
            io.github.izakyl.folkways.core.world.api.BlockWatch.flush(level.getServer());
            Buildings.survey(colony, level.getServer());
            helper.assertTrue(Buildings.all(colony).isEmpty(), "last removal retires the building");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void survivalBuildingRecord(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        BlockPos chest = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        colony.hold(PATTERN, new Claimed.Block(WorldPos.of(level, chest))).orElseThrow();
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        BlockPos anchor = helper.absolutePos(new BlockPos(3, 1, 3));
        Pattern pattern = Pattern.inline(PATTERN, SOURCE);
        Hint hint = new Hint.Zone(anchor, anchor.east().south());
        Chosen settings = Chosen.load(pattern.knobs(), new CompoundTag());
        var filed = Commissions.file(level, presence, pattern, hint, settings, Direction.NORTH, "Workshop",
            Optional.empty(), "", Optional.of(SOURCE));
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, filed::isDone, "pattern filed"))
            .thenExecute(() -> {
                helper.assertTrue(filed.join().filed(), "pattern commissioned");
                helper.assertTrue(Buildings.all(colony).isEmpty(), "unfinished site is not recorded");
            }).thenWaitUntil(() -> {
                var book = BlueprintBook.load(Reader.of(colony.kept(BuildContent.ID).getCompound("book")),
                    level.registryAccess());
                var order = book.allBuildOrders().getFirst();
                helper.assertTrue(presence.site(order.id()).isPresent(), "the commissioned site is open");
            }).thenExecute(() -> {
                for (BlockPos cell : cells(anchor)) {
                    level.setBlockAndUpdate(cell, Blocks.COBBLESTONE.defaultBlockState());
                }
            }).thenWaitUntil(() -> {
                presence.settle(level.getServer());
                helper.assertTrue(!Buildings.all(colony).isEmpty(), "site completed");
            }).thenExecute(() -> {
                try {
                    var records = Buildings.all(colony);
                    helper.assertValueEqual(records.size(), 1, "one completed site");
                    var record = records.getFirst();
                    helper.assertValueEqual(record.name(), "Workshop", "site name");
                    helper.assertValueEqual(record.source(), "pattern:" + PATTERN, "pattern source");
                    helper.assertValueEqual(Set.copyOf(record.cells()), cells(anchor), "met cells");
                    assertMarks(helper, record, anchor);
                } finally {
                    colony.raze();
                }
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void creativeBuildingRecord(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        BlockPos anchor = helper.absolutePos(new BlockPos(3, 1, 3));
        Pattern pattern = Pattern.inline(PATTERN, SOURCE);
        Hint hint = new Hint.Zone(anchor, anchor.east().south());
        Chosen settings = Chosen.load(pattern.knobs(), new CompoundTag());
        var raised = Rounds.drawOnce(level, pattern, hint, settings, Direction.NORTH)
            .thenCompose(once -> {
                var drafted = (Rounds.Once.Drafted) once;
                return BuildPackets.raised(level, presence, drafted.blueprint(), drafted.corner(), "pattern:" + PATTERN,
                    settings.save(), Direction.NORTH, drafted.marks(), Optional.empty());
            });
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, raised::isDone, "pattern raised"))
            .thenExecute(() -> {
                try {
                    helper.assertTrue(raised.join().filed(), "creative raise succeeded");
                    var records = Buildings.all(colony);
                    helper.assertValueEqual(records.size(), 1, "one raised building");
                    var record = records.getFirst();
                    helper.assertValueEqual(record.name(), "#1", "numbered site name");
                    helper.assertValueEqual(Set.copyOf(record.cells()), cells(anchor), "raised cells");
                    assertMarks(helper, record, anchor);
                    helper.assertTrue(level.getBlockState(anchor).is(Blocks.COBBLESTONE), "building placed");
                } finally {
                    colony.raze();
                }
            }).thenSucceed();
    }
}
