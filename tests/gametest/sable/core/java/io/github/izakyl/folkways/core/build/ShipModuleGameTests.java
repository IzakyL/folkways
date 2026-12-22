package io.github.izakyl.folkways.core.build;

import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.ServerBalloon;
import dev.eriksonn.aeronautics.content.blocks.hot_air.hot_air_burner.HotAirBurnerBlockEntity;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.build.ship.AssemblyDrawing;
import io.github.izakyl.folkways.core.build.ship.ShipAssemblies;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.build.ship.ShipEdits;
import io.github.izakyl.folkways.core.build.ship.ShipStyles;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkage;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.shell.create.control.HelmFixture;
import io.github.izakyl.folkways.core.shell.create.control.Typewriter;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShipModuleGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ShipModuleGameTests.class);
    }

    static ShipAssembly.Room room(String pattern) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "ship_" + pattern);
        var schema = Patterns.find(id).orElseThrow().knobs();
        return new ShipAssembly.Room(UUID.randomUUID(), id, Chosen.defaults(schema).save(), BlockPos.ZERO, Rotation.NONE);
    }

    static ShipAssembly attach(ShipAssemblies logic, ShipAssembly assembly, ShipAssembly.Room existing,
            String port, ShipAssembly.Room room, String newPort) {
        var snap = logic.snap(assembly, new ShipAssembly.End(existing.id(), port), room, newPort).stream()
            .filter(ShipAssemblies.Snap::fits).findFirst().orElseThrow();
        List<ShipAssembly.Room> rooms = new ArrayList<>(assembly.rooms());
        rooms.add(snap.room());
        List<ShipAssembly.Join> joins = new ArrayList<>(assembly.joins());
        joins.add(snap.join());
        return new ShipAssembly(rooms, joins);
    }

    private static BlockPos mark(Building building, String label) {
        var marked = building.marks().cells().getOrDefault("label:" + label, List.of());
        if (marked.isEmpty()) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("Missing mark " + label);
        }
        return marked.getFirst();
    }

    private static ShipAssembly dock(ShipAssemblies logic, ShipAssembly assembly, ShipAssembly.Room existing,
            String port, String pattern, String newPort) {
        var snap = logic.snap(assembly, new ShipAssembly.End(existing.id(), port), room(pattern), newPort).stream()
            .filter(ShipAssemblies.Snap::fits).findFirst().orElseThrow();
        return ShipEdits.add(logic, assembly, snap);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void rigidEnvelopeCarriesItsTailAndBlocksASecondBalloon(GameTestHelper helper) {
        var logic = new ShipAssemblies();
        var keel = room("keel");
        var assembly = new ShipAssembly(List.of(keel), List.of());
        assembly = dock(logic, assembly, keel, "bridge", "cockpit", "door");
        var cockpit = assembly.rooms().getLast();
        helper.assertTrue(assembly.nets().isEmpty(), "free keel outlets stay clear for docking");
        assembly = dock(logic, assembly, keel, "mast", "envelope", "mast");
        var envelope = assembly.rooms().getLast();
        assembly = dock(logic, assembly, envelope, "tail", "tail", "root");

        var knobs = envelope.knobs();
        knobs.putInt("length", 56);
        knobs.putInt("radius", 10);
        var edit = ShipEdits.retune(logic, assembly, envelope.id(), knobs);
        helper.assertTrue(edit instanceof ShipEdits.Done, "the longer envelope fits");
        var longer = ((ShipEdits.Done) edit).assembly();
        var tail = longer.rooms().getLast();
        var root = logic.geometry(tail).ports().get("root");
        helper.assertValueEqual(root.at(), envelope.origin().offset(0, 11, 28), "tail follows the new axis and stern");

        var roof = new ShipAssembly.End(cockpit.id(), "roof_mount");
        var snaps = logic.snap(longer, roof, room("lift"), "mount");
        helper.assertTrue(!snaps.isEmpty() && snaps.stream().noneMatch(ShipAssemblies.Snap::fits),
            "the envelope occupies the space above the cockpit");
        helper.succeed();
    }

    private static ShipAssembly rigidAirship(ShipAssemblies logic) {
        var keel = room("keel");
        var assembly = new ShipAssembly(List.of(keel), List.of());
        assembly = dock(logic, assembly, keel, "bridge", "cockpit", "door");
        assembly = dock(logic, assembly, keel, "mast", "envelope", "mast");
        var envelope = assembly.rooms().getLast();
        assembly = dock(logic, assembly, envelope, "tail", "tail", "root");
        for (String side : List.of("port", "starboard")) {
            assembly = dock(logic, assembly, keel, side, "nacelle", "strut");
        }
        return assembly;
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void rigidAirshipCarriesBothDrivesWhenTheOutriggersWiden(GameTestHelper helper) {
        var logic = new ShipAssemblies();
        var assembly = rigidAirship(logic);
        var keel = assembly.rooms().getFirst();
        helper.assertTrue(ShipEditorPackets.refusal(assembly).isEmpty(), "rigid airship accepted");

        var knobs = keel.knobs();
        knobs.putInt("span", 10);
        var edit = ShipEdits.retune(logic, assembly, keel.id(), knobs);
        helper.assertTrue(edit instanceof ShipEdits.Done, "widening the outriggers failed");
        var wider = ((ShipEdits.Done) edit).assembly();
        var check = logic.check(wider, ShipStyles.of(keel.pattern()).orElseThrow(), mod -> true);
        helper.assertTrue(check.problems().isEmpty(), "ship assembly rejected: " + check.problems());
        helper.assertTrue(check.hints().isEmpty(), "drive trouble: " + check.hints());
        helper.assertTrue(check.free().stream().noneMatch(end -> end.port().equals("drive")),
            "both nacelles join the keel shafts automatically");

        var marks = logic.compile(wider, "Airship", 0).marks().cells();
        var bearings = marks.getOrDefault("label:propeller", List.of());
        helper.assertValueEqual(bearings.size(), 2, "propeller bearings");
        helper.assertValueEqual(Math.abs(bearings.getFirst().getX() - bearings.getLast().getX()), 20,
            "the propellers ride with the outriggers");
        var burners = marks.getOrDefault("label:burner", List.of());
        helper.assertValueEqual(burners.size(), 4, "one burner per gas cell");
        helper.assertValueEqual(marks.getOrDefault("label:terminal", List.of()).size(),
            bearings.size() + burners.size(), "one helm terminal per actuator");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1000)
    public static void aBuiltRigidAirshipHasFourGasCellsAndTwoPoweredPropellers(GameTestHelper helper) {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        var logic = new ShipAssemblies();
        var blueprint = logic.compile(rigidAirship(logic), "Zeppelin", level.getGameTime()).blueprint();
        BlockPos corner = new BlockPos(480, 100, 320);
        forceAround(helper, corner);
        forceAround(helper, corner.south(32));
        BlockPos anchor = presence.lay(level, Hull.NEW, corner, blueprint).orElseThrow();
        var realm = (Realm.Frame) WorldPos.of(level, anchor).realm();
        var frame = WorldSpaces.frame(level, realm.structure()).orElseThrow();
        cleanupShip(helper, colony, realm);
        var raised = BuildPackets.raised(level, presence, blueprint, anchor, "blueprint:zeppelin",
            BuildPackets.maintenance(new CompoundTag(), false), Direction.NORTH, Marks.EMPTY, Optional.empty());
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, raised::isDone, "rigid airship printed"))
            .thenExecute(() -> {
                helper.assertTrue(raised.join().filed(), "rigid airship built");
                presence.laid(anchor, level);
                Building record = Buildings.all(colony).getFirst();
                var fuel = (net.minecraft.world.level.block.entity.HopperBlockEntity) level.getBlockEntity(
                    frame.storage(mark(record, "engine").above()));
                fuel.setItem(0, new ItemStack(Items.COAL_BLOCK, 4));
            })
            .thenWaitUntil(() -> {
                Building record = Buildings.all(colony).getFirst();
                var marks = record.marks().cells();
                for (BlockPos at : marks.get("label:propeller")) {
                    helper.assertTrue(level.getBlockEntity(frame.storage(at)) instanceof
                        com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity bearing
                        && bearing.isRunning(), "propeller turns at " + at);
                }
            })
            .thenExecute(() -> {
                Building record = Buildings.all(colony).getFirst();
                var marks = record.marks().cells();
                var writer = (Typewriter) level.getBlockEntity(frame.storage(mark(record, "helm")));
                var terminals = marks.get("label:terminal").stream().map(frame::storage).toList();
                helper.assertValueEqual(writer.points().size(), 6, "six controls");
                helper.assertValueEqual(Set.copyOf(writer.points()), Set.copyOf(terminals), "helm linked to all terminals");
                var linkage = Linkage.analyze(level, terminals);
                for (BlockPos at : marks.get("label:propeller")) {
                    helper.assertTrue(linkage.accepted().stream().anyMatch(mapping -> mapping.effect() == Linkage.Effect.rpm_scale
                        && mapping.effector().equals(new WorldPos(realm, at))), "helm reaches propeller: " + linkage);
                }
                Set<ServerBalloon> cells = new HashSet<>();
                for (BlockPos at : marks.get("label:burner")) {
                    helper.assertTrue(linkage.accepted().stream().anyMatch(mapping -> mapping.effect() == Linkage.Effect.redstone
                        && mapping.effector().equals(new WorldPos(realm, at))), "helm reaches burner: " + linkage);
                    var burner = (HotAirBurnerBlockEntity) level.getBlockEntity(frame.storage(at));
                    // As in HelmFlight, survey idle burners without firing them.
                    if (burner.getBalloon() == null) {
                        burner.tickBalloonLogic();
                    }
                    helper.assertTrue(burner.getBalloon() instanceof ServerBalloon, "no balloon at " + at);
                    var balloon = (ServerBalloon) burner.getBalloon();
                    helper.assertTrue(balloon.getCapacity() > 0, "empty gas cell at " + at);
                    cells.add(balloon);
                }
                helper.assertValueEqual(cells.size(), 4, "four independent gas cells");
                for (var cell : cells) {
                    helper.assertValueEqual(cell.getHeaters().size(), 1, "one heater per gas cell");
                }
                HelmFixture.checkHoverAllocation(helper, writer);
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void raisedLiftClearsTheCorridorAndItsGardens(GameTestHelper helper) {
        var logic = new ShipAssemblies();
        var base = room("cockpit");
        var knobs = base.knobs();
        knobs.putBoolean("gantry", true);
        var cockpit = new ShipAssembly.Room(base.id(), base.pattern(), knobs, base.origin(), base.rotation());
        var corridor = room("corridor");
        var power = room("power");
        var assembly = attach(logic, new ShipAssembly(List.of(cockpit), List.of()), cockpit, "roof_mount",
            room("lift"), "mount");
        assembly = attach(logic, assembly, cockpit, "door", corridor, "back");
        assembly = attach(logic, assembly, corridor, "front", power, "door");
        for (String side : List.of("left", "right")) {
            assembly = attach(logic, assembly, corridor, side, room("conservatory"), "door");
            assembly = dock(logic, assembly, power, side + "_mount", "fin", "mount");
        }
        assembly = dock(logic, assembly, power, "front_drive", "reverser", "input");
        var reverser = assembly.rooms().getLast();
        assembly = dock(logic, assembly, reverser, "output", "engine", "drive");
        var check = logic.check(assembly, ShipStyles.of(cockpit.pattern()).orElseThrow(), mod -> true);
        helper.assertTrue(check.free().isEmpty(), "mounts and shafts join together");
        helper.assertTrue(check.hints().isEmpty(), "shaft spins agree");
        helper.assertTrue(ShipEditorPackets.refusal(assembly).isEmpty(), "airship accepted");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void theEditorSavesAnAssemblyAsTheOwnersBlueprint(GameTestHelper helper) throws IOException {
        var logic = new ShipAssemblies();
        var cockpit = room("cockpit");
        var assembly = attach(logic, new ShipAssembly(List.of(cockpit), List.of()), cockpit, "door",
            room("corridor"), "back");
        helper.assertTrue(ShipEditorPackets.refusal(assembly).isEmpty(), "assembly accepted");
        helper.assertValueEqual(ShipEditorPackets.refusal(new ShipAssembly(List.of(), List.of())),
            Optional.of("empty"), "empty assembly refused");

        var server = helper.getLevel().getServer();
        UUID owner = UUID.randomUUID();
        String name = "gametest_ship_editor_" + UUID.randomUUID();
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Shelves.NAMESPACE, Templates.BLUEPRINT + name);
        try {
            ShipEditorPackets.saveBlueprint(server, owner, name, assembly, false);
            var file = Templates.blueprint(id).orElseThrow();
            helper.assertValueEqual(BlueprintShelf.owner(file), Optional.of(owner), "blueprint owner");
            var drawing = AssemblyDrawing.load(Reader.of(file.getCompound(AssemblyDrawing.TAG)));
            helper.assertValueEqual(drawing.assembly(), assembly, "blueprint retains assembly");

            try {
                ShipEditorPackets.saveBlueprint(server, owner, name, assembly, false);
                helper.fail("expected refusal: name_taken");
            } catch (BlueprintShelf.Refusal refusal) {
                helper.assertValueEqual(refusal.key, "folkways.blueprints.name_taken", "duplicate name refused");
            }
            ShipEditorPackets.saveBlueprint(server, owner, name, assembly, true);
        } finally {
            if (Files.exists(BlueprintShelf.file(name, ".nbt"))) {
                BlueprintShelf.delete(name, true);
            }
            Templates.reload(helper.getLevel().getServer().getResourceManager());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1000)
    public static void assemblesAndEditsAnAirship(GameTestHelper helper) {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        var logic = new ShipAssemblies();
        var cockpit = room("cockpit");
        var corridor = room("corridor");
        var power = room("power");
        var engine = room("engine");
        var assembly = attach(logic, new ShipAssembly(List.of(cockpit), List.of()), cockpit, "door", corridor, "back");
        assembly = attach(logic, assembly, corridor, "front", power, "door");
        assembly = attach(logic, assembly, power, "front_drive", engine, "drive");
        List<ShipAssembly.Join> joints = new ArrayList<>(assembly.joins());
        joints.add(new ShipAssembly.Join(new ShipAssembly.End(power.id(), "front_mount"),
            new ShipAssembly.End(engine.id(), "mount")));
        assembly = new ShipAssembly(assembly.rooms(), joints);
        var built = logic.compile(assembly, "Airship", level.getGameTime());
        BlockPos corner = new BlockPos(180, 100, 320);
        forceAround(helper, corner);
        Blueprint blueprint = StructureNbt.toBlueprint(
            built.template(net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion()),
            level.registryAccess(), UUID.randomUUID(), "Airship", level.getGameTime(),
            StructureNbt.AirMeaning.UNCONSTRAINED, BlueprintBook.maxCaptureBlocks()).orElseThrow();
        helper.assertValueEqual(blueprint.assembly(), built.blueprint().assembly(), "blueprint file retains assembly");
        var placed = presence.lay(level, Hull.NEW, corner, blueprint).orElseThrow();
        var realm = (Realm.Frame) WorldPos.of(level, placed).realm();
        var frame = WorldSpaces.frame(level, realm.structure()).orElseThrow();
        cleanupShip(helper, colony, realm);
        var raised = BuildPackets.raised(level, presence, blueprint, placed, "blueprint:airship",
            BuildPackets.maintenance(new CompoundTag(), false), Direction.NORTH, Marks.EMPTY, Optional.empty());
        ShipAssembly before = built.blueprint().assembly().orElseThrow().assembly();
        CompletableFuture<io.github.izakyl.folkways.core.front.api.operation.Commissioning.Result>[] edited = new CompletableFuture[1];
        BlockPos[] bearing = {null};
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, raised::isDone, "assembly printed"))
            .thenExecute(() -> {
                helper.assertTrue(raised.join().filed(), "assembly printed");
                presence.laid(placed, level);
                Building record = Buildings.all(colony).getFirst();
                helper.assertValueEqual(record.assembly().orElseThrow().assembly(), before, "assembly retained");
                BlockPos terminal = frame.storage(mark(record, "terminal"));
                BlockPos helm = frame.storage(mark(record, "helm"));
                helper.assertTrue(level.getBlockEntity(helm) instanceof Typewriter,
                    "helm at " + helm + " is " + level.getBlockState(helm));
                Typewriter writer = (Typewriter) level.getBlockEntity(helm);
                helper.assertValueEqual(writer.points(), List.of(terminal), "helm linked to engine");
                bearing[0] = mark(record, "propeller");
                var fuel = (net.minecraft.world.level.block.entity.HopperBlockEntity) level.getBlockEntity(
                    frame.storage(mark(record, "engine").above()));
                fuel.setItem(0, new ItemStack(Items.COAL_BLOCK, 4));
            })
            .thenWaitUntil(() -> helper.assertTrue(bearing[0] != null && level.getBlockEntity(frame.storage(bearing[0])) instanceof
                com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity turning
                && turning.isRunning(), "propeller turns"))
            .thenExecute(() -> {
                Building record = Buildings.all(colony).getFirst();
                var linkage = Linkage.analyze(level, List.of(frame.storage(mark(record, "terminal"))));
                helper.assertTrue(linkage.accepted().stream().anyMatch(mapping -> mapping.effect() == Linkage.Effect.rpm_scale
                    && mapping.effector().equals(new WorldPos(realm, bearing[0]))), "linkage reaches propeller: " + linkage);
                HelmFixture.checkSingleDrive(helper, (Typewriter) level.getBlockEntity(frame.storage(mark(record, "helm"))));
                var oldCorridor = before.rooms().stream().filter(r -> r.id().equals(corridor.id())).findFirst().orElseThrow();
                CompoundTag knobs = oldCorridor.knobs();
                knobs.putInt("length", 10);
                List<ShipAssembly.Room> moved = before.rooms().stream().map(r -> {
                    if (r.id().equals(corridor.id())) {
                        return new ShipAssembly.Room(r.id(), r.pattern(), knobs, r.origin(), r.rotation());
                    }
                    if (r.id().equals(power.id()) || r.id().equals(engine.id())) {
                        return new ShipAssembly.Room(r.id(), r.pattern(), r.knobs(), r.origin().south(2), r.rotation());
                    }
                    return r;
                }).toList();
                var replacement = attach(logic, new ShipAssembly(moved, before.joins()), corridor, "left",
                    room("cabin"), "door");
                edited[0] = ShipConstruction.edit(colony, level, record.id(), replacement, true, Optional.empty());
            })
            .thenWaitUntil(AsyncWait.until(helper, () -> edited[0] != null && edited[0].isDone(), "edit printed"))
            .thenExecute(() -> {
                helper.assertTrue(edited[0].join().filed(), "edit succeeded");
                Building record = Buildings.all(colony).getFirst();
                helper.assertValueEqual(record.assembly().orElseThrow().assembly().rooms().size(), 5, "cabin added");
                helper.assertTrue(record.marks().cells().containsKey("label:bed"), "cabin bed recorded");
                helper.assertTrue(level.getBlockState(frame.storage(mark(record, "bed"))).getBlock() instanceof
                    net.minecraft.world.level.block.BedBlock, "cabin built in frame");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void completionLinksBombRacksToHelm(GameTestHelper helper) {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        var logic = new ShipAssemblies();
        var cockpit = room("cockpit");
        var assembly = attach(logic, new ShipAssembly(List.of(cockpit), List.of()),
            cockpit, "door", room("bomb_bay"), "door");
        var built = logic.compile(assembly, "Bomb bay", level.getGameTime());
        BlockPos corner = new BlockPos(360, 100, 320);
        forceAround(helper, corner);
        BlockPos anchor = presence.lay(level, Hull.NEW, corner, built.blueprint()).orElseThrow();
        var realm = (Realm.Frame) WorldPos.of(level, anchor).realm();
        var frame = WorldSpaces.frame(level, realm.structure()).orElseThrow();
        cleanupShip(helper, colony, realm);
        var raised = BuildPackets.raised(level, presence, built.blueprint(), anchor, "blueprint:bomb_bay",
            BuildPackets.maintenance(new CompoundTag(), false), Direction.NORTH, Marks.EMPTY, Optional.empty());
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, raised::isDone, "bomb bay printed"))
            .thenExecute(() -> {
                helper.assertTrue(raised.join().filed(), "bomb bay built");
                presence.laid(anchor, level);
                Building record = Buildings.all(colony).getFirst();
                Typewriter writer = (Typewriter) level.getBlockEntity(frame.storage(mark(record, "helm")));
                var racks = ShipTerminals.marked(record, "bomb_bay", frame);
                helper.assertValueEqual(racks.size(), 2, "both racks built");
                helper.assertValueEqual(Set.copyOf(writer.stations()), Set.copyOf(racks), "helm linked to both racks");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void aMountedLiftHasAHelmControlledBurner(GameTestHelper helper) {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        var logic = new ShipAssemblies();
        var cockpit = room("cockpit");
        var lift = room("lift");
        var assembly = attach(logic, new ShipAssembly(List.of(cockpit), List.of()), cockpit, "roof_mount", lift, "mount");
        var built = logic.compile(assembly, "Lift", level.getGameTime());
        BlockPos corner = new BlockPos(240, 100, 320);
        forceAround(helper, corner);
        BlockPos anchor = presence.lay(level, Hull.NEW, corner, built.blueprint()).orElseThrow();
        var realm = (Realm.Frame) WorldPos.of(level, anchor).realm();
        var frame = WorldSpaces.frame(level, realm.structure()).orElseThrow();
        cleanupShip(helper, colony, realm);
        var raised = BuildPackets.raised(level, presence, built.blueprint(), anchor, "blueprint:lift",
            BuildPackets.maintenance(new CompoundTag(), false), Direction.NORTH, Marks.EMPTY, Optional.empty());
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, raised::isDone, "lift printed"))
            .thenExecute(() -> {
                helper.assertTrue(raised.join().filed(), "lift built");
                presence.laid(anchor, level);
                Building record = Buildings.all(colony).getFirst();
                BlockPos terminal = frame.storage(mark(record, "terminal"));
                BlockPos helm = frame.storage(mark(record, "helm"));
                helper.assertTrue(level.getBlockEntity(helm) instanceof Typewriter, "helm stands");
                Typewriter writer = (Typewriter) level.getBlockEntity(helm);
                helper.assertValueEqual(writer.points(), List.of(terminal), "helm linked to burner terminal");
                BlockPos burner = mark(record, "burner");
                helper.assertValueEqual(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                    level.getBlockState(frame.storage(burner)).getBlock()).toString(), "aeronautics:adjustable_burner",
                    "burner stands on mount");
                helper.assertTrue(record.marks().cells().get("label:balloon").size() > 40, "envelope built");
                var result = Linkage.analyze(level, List.of(terminal));
                helper.assertTrue(result.accepted().stream().anyMatch(mapping -> mapping.effect() == Linkage.Effect.redstone
                    && mapping.effector().equals(new WorldPos(realm, burner))), "linkage reaches burner: " + result);
            }).thenWaitUntil(() -> {
                Building record = Buildings.all(colony).getFirst();
                var helm = (Typewriter) level.getBlockEntity(frame.storage(mark(record, "helm")));
                HelmFixture.checkSingleDrive(helper, helm);
                HelmFixture.checkOrders(helper, colony, helm);
            }).thenWaitUntil(() -> {
                Building record = Buildings.all(colony).getFirst();
                var helm = (Typewriter) level.getBlockEntity(frame.storage(mark(record, "helm")));
                HelmFixture.checkStaffed(helper, colony, helm);
            }).thenWaitUntil(() -> {
                Building record = Buildings.all(colony).getFirst();
                var helm = (Typewriter) level.getBlockEntity(frame.storage(mark(record, "helm")));
                HelmFixture.checkRelease(helper, colony, helm);
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1000)
    public static void routesPowerBetweenSeparatedRooms(GameTestHelper helper) {
        var level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        var logic = new ShipAssemblies();
        var power = room("power");
        var engine = room("engine");
        engine = new ShipAssembly.Room(engine.id(), engine.pattern(), engine.knobs(), new BlockPos(0, 0, -9), Rotation.NONE);
        var assembly = new ShipAssembly(List.of(power, engine), List.of());
        var built = logic.compile(assembly, "Routed power", level.getGameTime());
        var routed = built.blueprint().assembly().orElseThrow().assembly();
        var net = routed.nets().stream().filter(each -> each.type().equals("shaft")).findFirst().orElseThrow();
        helper.assertTrue(!net.cells().isEmpty(), "shaft net routed");
        var cabin = room("cabin");
        cabin = new ShipAssembly.Room(cabin.id(), cabin.pattern(), cabin.knobs(), new BlockPos(20, 0, 0), Rotation.NONE);
        var expanded = logic.route(new ShipAssembly(List.of(power, engine, cabin), List.of(), routed.nets()));
        helper.assertValueEqual(expanded.nets(), routed.nets(), "unrelated room does not disturb the route");
        BlockPos corner = new BlockPos(180, 100, 420);
        forceAround(helper, corner);
        BlockPos anchor = presence.lay(level, Hull.NEW, corner, built.blueprint()).orElseThrow();
        var realm = (Realm.Frame) WorldPos.of(level, anchor).realm();
        var frame = WorldSpaces.frame(level, realm.structure()).orElseThrow();
        cleanupShip(helper, colony, realm);
        var raised = BuildPackets.raised(level, presence, built.blueprint(), anchor, "blueprint:routed_power",
            BuildPackets.maintenance(new CompoundTag(), false), Direction.NORTH, Marks.EMPTY, Optional.empty());
        BlockPos[] drive = {null};
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, raised::isDone, "routed ship printed"))
            .thenExecute(() -> {
                helper.assertTrue(raised.join().filed(), "routed ship printed");
                presence.laid(anchor, level);
                Building record = Buildings.all(colony).getFirst();
                var drawing = record.assembly().orElseThrow();
                BlockPos origin = record.anchor().cell().offset(drawing.origin());
                for (var cell : net.cells()) {
                    helper.assertValueEqual(level.getBlockState(frame.storage(origin.offset(cell.at()))), cell.state(),
                        "routed block exists");
                }
                drive[0] = frame.storage(origin.offset(new BlockPos(0, 0, -9)));
                var fuel = (net.minecraft.world.level.block.entity.HopperBlockEntity) level.getBlockEntity(
                    frame.storage(mark(record, "engine").above()));
                fuel.setItem(0, new ItemStack(Items.COAL_BLOCK, 4));
            })
            .thenWaitUntil(() -> helper.assertTrue(drive[0] != null && level.getBlockEntity(drive[0]) instanceof
                com.simibubi.create.content.kinetics.base.KineticBlockEntity driven && driven.getSpeed() < 0,
                "consumer drive turns in the required direction"))
            .thenSucceed();
    }

    private static void forceAround(GameTestHelper helper, BlockPos corner) {
        for (int x = (corner.getX() - 8) >> 4; x <= (corner.getX() + 32) >> 4; x++) {
            for (int z = (corner.getZ() - 8) >> 4; z <= (corner.getZ() + 32) >> 4; z++) {
                int cx = x;
                int cz = z;
                if (helper.getLevel().setChunkForced(cx, cz, true)) {
                    Cleanup.on(helper, () -> helper.getLevel().setChunkForced(cx, cz, false));
                }
            }
        }
    }

    private static void cleanupShip(GameTestHelper helper, Colony colony, Realm.Frame realm) {
        Cleanup.on(helper, () -> {
            colony.raze();
            var level = helper.getLevel();
            var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level);
            var ship = container.getSubLevel(realm.structure());
            if (ship != null) {
                io.github.izakyl.folkways.core.world.api.Shipyards.release(level.getServer(), realm.structure());
                container.removeSubLevel(ship, dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason.REMOVED);
            }
        });
    }
}
