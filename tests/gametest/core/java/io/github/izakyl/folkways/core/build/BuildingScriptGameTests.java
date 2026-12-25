package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.travel.internal.graph.Roamer;
import io.github.izakyl.folkways.core.travel.internal.graph.Roaming;
import io.github.izakyl.folkways.core.travel.internal.graph.WayGraph;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeKinds;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.Fields;
import io.github.izakyl.folkways.core.work.support.walk.Walking;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.script.api.ColonyScripts;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BuildingScriptGameTests {

    private static final ResourceLocation PATTERN = ResourceLocation.parse("folkways_core:test/post");

    private static final String SOURCE = """
        load("folkways_vanilla:materials.star", "MASONRY")
        load("//scripts/register_bed", "register_bed")

        def draw(site):
            return [
                blocks("floor", {point(0, 0, 0): "minecraft:stone", point(1, 0, 0): "minecraft:stone"}),
                blocks("bed", {point(0, 1, 0): "minecraft:red_bed[facing=east,part=foot]"}, labels = ["bed"]),
                blocks("head", {point(1, 1, 0): "minecraft:red_bed[facing=east,part=head]"}),
            ]

        def on_built(b):
            for cell in b.find(label = "bed"):
                register_bed(b, cell)
            if "minecraft:stone" not in MASONRY:
                fail("missing materials")
            p = b.local(0, 0, 0)
            corner = {"x": p[0], "y": p[1], "z": p[2]}
            set("facilities/hall", {"kind": "folkways_vanilla:damage_control", "dimension": b.dim,
                                  "from": corner, "to": corner})
        """;

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(BuildingScriptGameTests.class);
    }

    private static final ResourceLocation NODE = ResourceLocation.parse("folkways_core:test_script_node");

    @SubscribeEvent
    public static void declare(Declaring event) {
        event.nodeKind(
            new NodeKinds.Kind(NODE, true, (level, id, at, parameters) ->
                new Node() {
                    @Override
                    public NodeSpec spec() {
                        return NodeSpec.of(id, NODE,
                            new WorkSite.AtBlock(at),
                            Stances.at(at),
                            Workload.Once.of(20)).done();
                    }

                    @Override
                    public Outcome commit(
                            ServerLevel world,
                            Worker who) {
                        return Outcome.done();
                    }
                }, (level, at, parameters) -> true));
    }

    private static Building record(GameTestHelper helper, String source, BlockPos at, int length) {
        return new Building(UUID.randomUUID(), source, new CompoundTag(), "Script",
            WorldPos.of(helper.getLevel(), at), Direction.NORTH,
            IntStream.range(0, length).mapToObj(at::east).toList(),
            Marks.EMPTY, helper.getLevel().getGameTime());
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void tornDownBuildingsAreRetired(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var at = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        var building = Buildings.completed(colony, new Building(UUID.randomUUID(), "test", new CompoundTag(),
            "Workshop", WorldPos.of(level, at), Direction.NORTH, List.of(at), Marks.EMPTY, level.getGameTime()));
        Buildings.survey(colony, level.getServer());
        helper.assertTrue(Buildings.all(colony).contains(building), "standing building is retained");
        level.removeBlock(at, false);
        io.github.izakyl.folkways.core.world.api.BlockWatch.flush(level.getServer());
        Buildings.survey(colony, level.getServer());
        helper.assertTrue(Buildings.all(colony).isEmpty(), "fully torn down building is retired");
        colony.raze();
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void completionKeepsMostSevereListenerResult(GameTestHelper helper) {
        var colony = Colonies.mint(helper.getLevel().getServer());
        var first = io.github.izakyl.folkways.core.build.api.BuildingCompletion.listen(
            (c, l, a, s) -> io.github.izakyl.folkways.core.build.api.BuildingCompletion.Result.TOO_LARGE);
        var second = io.github.izakyl.folkways.core.build.api.BuildingCompletion.listen(
            (c, l, a, s) -> io.github.izakyl.folkways.core.build.api.BuildingCompletion.Result.CREATED);
        try {
            helper.assertValueEqual(io.github.izakyl.folkways.core.build.api.BuildingCompletion.publish(
                colony, helper.getLevel(), BlockPos.ZERO, new net.minecraft.core.Vec3i(1, 1, 1)),
                io.github.izakyl.folkways.core.build.api.BuildingCompletion.Result.TOO_LARGE,
                "a later success cannot hide an earlier refusal");
        } finally {
            second.run();
            first.run();
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void namedWorkNodes(GameTestHelper helper) {
        var colony = Colonies.mint(helper.getLevel().getServer());
        var where = helper.absolutePos(new BlockPos(2, 1, 2));
        try {
            var building = Buildings.completed(colony, record(helper, "pattern:" + PATTERN, where, 1),
                Optional.of("""
                    def on_built(b):
                        set("nodes/inside", {"kind": "folkways_core:test_script_node", "at": b.local(0, 0, 0)})
                        set("nodes/outside", {"kind": "folkways_core:test_script_node", "at": b.local(50, 0, 0)})
                    """));
            helper.assertValueEqual(building.ledger().size(), 1, "inside node registered");
            helper.assertValueEqual(building.problems().size(), 1, "outside node rejected");
            var context = new StateContext(colony, new Actor.Building(building.id()), Scope.COLONY);
            helper.assertTrue(!StateRegistry.STATES.snapshot(context, false).get("nodes/inside").isJsonNull(),
                "work node exists");
            helper.assertTrue(Buildings.undo(colony, building).failed().isEmpty(), "undo successful");
            helper.assertTrue(StateRegistry.STATES.snapshot(context, false).get("nodes/inside").isJsonNull(),
                "work node withdrawn");
            helper.succeed();
        } finally {
            colony.raze();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void oversizedSnapshot(GameTestHelper helper) {
        var colony = Colonies.mint(helper.getLevel().getServer());
        var where = helper.absolutePos(new BlockPos(2, 1, 2));
        try {
            var source = new StringBuilder();
            for (int index = 0; index < 9; index++) {
                String name = "large_" + index;
                ColonyScripts.write(colony, name, "value = 1\n#" + "x".repeat(15_000));
                source.append("load(\"//scripts/").append(name).append("\", v").append(index)
                    .append(" = \"value\")\n");
            }
            source.append("""
                def on_built(b):
                    set("fields/large", {"field": "comfort", "at": b.local(0, 0, 0),
                                         "strength": v0, "radius": 8})
                """);
            var record = Buildings.completed(colony, record(helper, "pattern:" + PATTERN, where, 1),
                Optional.of(source.toString()));
            helper.assertValueEqual(record.ledger().size(), 1, "script still ran");
            helper.assertValueEqual(record.problems(), List.of(BuildingScripts.SNAPSHOT_SIZE), "size problem");
            helper.assertTrue(record.script().isEmpty(), "oversized sources were not saved");
            ColonyScripts.write(colony, "large_0", "value = 2");
            helper.assertTrue(Buildings.rerun(colony, record).failed().isEmpty(), "fallback rerun succeeded");
            var rerun = Buildings.all(colony).getFirst();
            helper.assertValueEqual(rerun.ledger().size(), 1, "fallback script ran");
            helper.assertTrue(!record.ledger().getFirst().after().equals(rerun.ledger().getFirst().after()),
                "fallback used the current library");
            helper.succeed();
        } finally {
            colony.raze();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void serverScriptsOnly(GameTestHelper helper) {
        var colony = Colonies.mint(helper.getLevel().getServer());
        var old = FolkwaysConfig.BUILDING_SCRIPTS.get();
        var where = helper.absolutePos(new BlockPos(2, 1, 2));
        try {
            FolkwaysConfig.BUILDING_SCRIPTS.set(
                FolkwaysConfig.BuildingScripts.SERVER);
            String source = "pattern:folkways_core:script_permissions";
            var uploaded = Buildings.completed(colony, record(helper, source, where, 2),
                Optional.of("def on_built(b):\n    fail(\"uploaded script ran\")"));
            helper.assertTrue(uploaded.ledger().isEmpty() && uploaded.problems().isEmpty(), "uploaded script skipped");
            var installed = Buildings.completed(colony, record(helper, source, where, 2));
            helper.assertValueEqual(installed.ledger().size(), 1, "data-pack script ran: " + installed.problems());
            helper.succeed();
        } finally {
            FolkwaysConfig.BUILDING_SCRIPTS.set(old);
            colony.raze();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void captureCarriesScript(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var at = helper.absolutePos(new BlockPos(2, 1, 2));
        var box = BoundingBox.fromCorners(at, at.east());
        String name = "test_capture_" + UUID.randomUUID().toString().replace("-", "");
        var source = "pattern:" + PATTERN;
        Buildings.completed(colony, record(helper, source, at, 2), Optional.of("""
            def on_built(b):
                set("fields/captured", {"field": "comfort", "at": b.local(0, 0, 0), "strength": 3, "radius": 8})
            """));
        var original = Buildings.all(colony).getFirst();
        Buildings.undo(colony, original);
        level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(at.east(), Blocks.STONE.defaultBlockState());
        try {
            BuildPackets.saveCapture(name, BlueprintCapture.read(level, box, pos -> true),
                BlueprintCapture.script(colony, level, box));
        } catch (IOException failure) {
            colony.raze();
            throw new IllegalStateException(failure);
        }
        try {
            Templates.reload(level.getServer().getResourceManager());
            var id = ResourceLocation.parse("local:blueprint/" + name);
            helper.assertTrue(Templates.script(id).isPresent(), "same-named script loaded");
            var shape = StructureNbt.toBlueprint(Templates.blueprint(id).orElseThrow(), level.registryAccess(),
                UUID.randomUUID(), "Capture", level.getGameTime(),
                StructureNbt.AirMeaning.EXCAVATE, 100).orElseThrow();
            var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
            var raised = BuildPackets.raised(level, presence, shape, at.south(3), "blueprint:" + id,
                new CompoundTag(), Direction.NORTH, Marks.EMPTY, Optional.empty());
            helper.startSequence().thenWaitUntil(AsyncWait.until(helper, raised::isDone, "captured blueprint raised"))
                .thenExecute(() -> {
                    try {
                        helper.assertTrue(raised.join().filed(), "captured blueprint placed");
                        var placed = Buildings.all(colony).getLast();
                        helper.assertValueEqual(placed.ledger().size(), 1, "captured script ran: " + placed.problems());
                    } finally {
                        cleanupCapture(name, level);
                        colony.raze();
                    }
                }).thenSucceed();
        } catch (RuntimeException failure) {
            cleanupCapture(name, level);
            colony.raze();
            throw failure;
        }
    }

    private static void cleanupCapture(String name, ServerLevel level) {
        try {
            Files.deleteIfExists(Templates.BLUEPRINTS.path().resolve(name + ".nbt"));
            Files.deleteIfExists(Templates.BLUEPRINTS.path().resolve(name + ".star"));
            Files.deleteIfExists(Templates.SHELF.path().resolve(name + ".nbt"));
            Templates.reload(level.getServer().getResourceManager());
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void buildingField(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var at = helper.absolutePos(new BlockPos(2, 1, 2));
        try {
            double before = Fields.value(level, Fields.COMFORT, at);
            var building = Buildings.completed(colony, record(helper, "pattern:" + PATTERN, at, 1),
                Optional.of("""
                    def on_built(b):
                        set("fields/garden", {"field": "comfort", "at": b.local(0, 0, 0),
                                              "strength": 3, "radius": 8})
                    """));
            helper.assertValueEqual(building.ledger().size(), 1, "field registered: " + building.problems());
            helper.assertTrue(Fields.value(level, Fields.COMFORT, at) > before, "comfort raised");
            helper.assertTrue(Buildings.undo(colony, building).failed().isEmpty(), "undo field");
            helper.assertTrue(Fields.published(level, colony.id()).isEmpty(), "field withdrawn");
            helper.assertTrue(Fields.value(level, Fields.COMFORT, at) == before, "comfort restored");
            helper.succeed();
        } finally {
            colony.raze();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void inlinePattern(GameTestHelper helper) {
        pattern(helper, false);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void outsideWrite(GameTestHelper helper) {
        pattern(helper, true);
    }

    private static void pattern(GameTestHelper helper, boolean outside) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        var anchor = helper.absolutePos(new BlockPos(3, 1, 3));
        ColonyScripts.write(colony, "register_bed", """
            def register_bed(b, cell):
                set(b.block_path(cell), {"as": "bed"})
            """);
        String source = outside ? SOURCE.replace("    p = b.local",
            "    set(b.block_path(b.local(100, 0, 0)), {\"as\": \"bed\"})\n    p = b.local") : SOURCE;
        var pattern = Pattern.inline(PATTERN, source);
        var settings = Chosen.load(pattern.knobs(), new CompoundTag());
        BlockPos chest = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        colony.hold(PATTERN, new Claimed.Block(WorldPos.of(level, chest))).orElseThrow();
        var filed = Commissions.file(level, presence, pattern, new Hint.Zone(anchor, anchor.east()), settings,
            Direction.NORTH, "Workshop", Optional.empty(), "", Optional.of(source));
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, filed::isDone, "pattern filed"))
            .thenExecute(() -> helper.assertTrue(filed.join().filed(), "pattern commissioned"))
            .thenWaitUntil(() -> {
                var book = BlueprintBook.load(Reader.of(colony.kept(BuildContent.ID).getCompound("book")),
                    level.registryAccess());
                helper.assertTrue(presence.site(book.allBuildOrders().getFirst().id()).isPresent(), "site open");
            }).thenExecute(() -> {
                level.setBlockAndUpdate(anchor, Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(anchor.east(), Blocks.STONE.defaultBlockState());
                var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
                level.setBlockAndUpdate(anchor.above(), bed.setValue(BedBlock.PART, BedPart.FOOT));
                level.setBlockAndUpdate(anchor.east().above(), bed.setValue(BedBlock.PART, BedPart.HEAD));
            }).thenWaitUntil(() -> {
                presence.settle(level.getServer());
                helper.assertTrue(!Buildings.all(colony).isEmpty(), "site completed");
            }).thenExecute(() -> {
                try {
                    var record = Buildings.all(colony).getFirst();
                    helper.assertValueEqual(record.problems().size(), outside ? 1 : 0, record.problems().toString());
                    helper.assertValueEqual(record.ledger().size(), 2, "two successful writes");
                    var snapshot = StateRegistry.STATES.snapshot(
                        new StateContext(colony, new Actor.Building(record.id()), Scope.COLONY), false);
                    var bed = record.ledger().stream().filter(entry -> entry.path().startsWith("blocks/"))
                        .findFirst().orElseThrow();
                    helper.assertTrue(!snapshot.get(bed.path()).isJsonNull(), "bed registered");
                    var facility = record.ledger().stream().filter(entry -> entry.path().startsWith("facilities/"))
                        .findFirst().orElseThrow();
                    helper.assertTrue(colony.claim(UUID.fromString(facility.path().substring("facilities/".length())))
                        .isPresent(), "facility created");
                } finally {
                    colony.raze();
                }
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void blueprintScript(GameTestHelper helper) {
        blueprint(helper, false);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void syntaxError(GameTestHelper helper) {
        blueprint(helper, true);
    }

    private static void blueprint(GameTestHelper helper, boolean broken) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        var anchor = helper.absolutePos(new BlockPos(3, 1, 3));
        var id = ResourceLocation.parse("folkways_core:blueprint/" + (broken ? "post_broken" : "post_bed"));
        var shape = StructureNbt.toBlueprint(Templates.blueprint(id).orElseThrow(), level.registryAccess(),
            UUID.randomUUID(), "Bed", level.getGameTime(), StructureNbt.AirMeaning.EXCAVATE, 100).orElseThrow();
        var raised = BuildPackets.raised(level, presence, shape, anchor, "blueprint:" + id,
            new CompoundTag(), Direction.NORTH, Marks.EMPTY, Optional.empty());
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, raised::isDone, "blueprint raised"))
            .thenExecute(() -> {
                try {
                    helper.assertTrue(raised.join().filed(), "blueprint raised");
                    var record = Buildings.all(colony).getFirst();
                    helper.assertValueEqual(record.problems().size(), broken ? 1 : 0, record.problems().toString());
                    helper.assertValueEqual(record.ledger().size(), broken ? 0 : 1, "script writes");
                    var snapshot = StateRegistry.STATES.snapshot(
                        new StateContext(colony, new Actor.Building(record.id()), Scope.COLONY), false);
                    String path = "blocks/" + level.dimension().location() + "/" + anchor.getX() + ","
                        + (anchor.getY() + 1) + "," + anchor.getZ();
                    helper.assertValueEqual(snapshot.get(path).isJsonNull(), broken, "bed registration");
                } finally {
                    colony.raze();
                }
            }).thenSucceed();
    }
}
