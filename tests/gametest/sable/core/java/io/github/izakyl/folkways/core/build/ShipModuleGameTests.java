package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.HullSocket;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkage;
import io.github.izakyl.folkways.core.shell.create.control.Typewriter;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShipModuleGameTests {

    private static final ResourceLocation CABIN = ResourceLocation.fromNamespaceAndPath("folkways_vanilla",
        "ship_cabin");
    private static final ResourceLocation COCKPIT = ResourceLocation.fromNamespaceAndPath("folkways_vanilla",
        "ship_cockpit");
    private static final ResourceLocation ENGINE = ResourceLocation.fromNamespaceAndPath("folkways_vanilla",
        "ship_engine");
    private static final ResourceLocation POWER = ResourceLocation.fromNamespaceAndPath("folkways_vanilla",
        "ship_power");
    private static final ResourceLocation LIFT = ResourceLocation.fromNamespaceAndPath("folkways_vanilla",
        "ship_lift");
    private static final ResourceLocation GEAR = ResourceLocation.fromNamespaceAndPath("folkways_vanilla",
        "ship_gear");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ShipModuleGameTests.class);
    }

    private static BuildPresence presence(Colony colony) {
        return colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
    }

    private static CompletableFuture<Commissions.Said> module(SableShipyardGameTests.Deck deck, Colony colony,
            ResourceLocation id, BlockPos local, Direction facing) {
        Pattern pattern = Patterns.find(id).orElseThrow(() -> new AssertionError("no pattern " + id));
        Hint.Socket hint = new Hint.Socket(deck.stored(local), facing, HullSocket.FREE, deck.ship().getUniqueId());
        return ShipModules.raise(deck.level(), presence(colony), pattern, hint,
            Chosen.load(pattern.knobs(), new CompoundTag()), facing, false, Optional.empty(), Optional.empty());
    }

    private static Building built(Colony colony, ResourceLocation pattern) {
        return Buildings.all(colony).stream().filter(building -> building.source().equals("pattern:" + pattern))
            .findFirst().orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException(
                "nothing built from " + pattern + " among " + Buildings.all(colony).stream().map(Building::source)
                    .toList()));
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void aNewCabinIsJoinedToTheOneAboardByACorridor(GameTestHelper helper) {
        var deck = SableShipyardGameTests.deck(helper, new BlockPos(40, 100, 120), 6);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        BlockPos first = deck.deck().offset(-2, 0, -1);
        BlockPos second = deck.deck().offset(2, 0, 2);
        CompletableFuture<Commissions.Said>[] raised = new CompletableFuture[2];
        raised[0] = module(deck, colony, CABIN, first, Direction.NORTH);
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> raised[0].isDone(), "first cabin raised"))
            .thenExecute(() -> {
                helper.assertTrue(raised[0].join().filed(), "the first cabin stands: " + raised[0].join().message());
                raised[1] = module(deck, colony, CABIN, second, Direction.SOUTH);
            })
            .thenWaitUntil(AsyncWait.until(helper, () -> raised[1] != null && raised[1].isDone(),
                "second cabin raised"))
            .thenExecute(() -> {
                helper.assertTrue(raised[1].join().filed(), "the second cabin stands: " + raised[1].join().message());
                helper.assertTrue(Buildings.all(colony).size() == 3, "two cabins and a corridor: "
                    + raised[1].join().message().getString() + " aboard "
                    + ShipSockets.recorded(level, deck.ship().getUniqueId()));
                Building corridor = built(colony, ResourceLocation.fromNamespaceAndPath("folkways_vanilla",
                    "ship_corridor"));
                List<BlockPos> laid = corridor.marks().cells().getOrDefault("label:corridor", List.of());
                helper.assertTrue(!laid.isEmpty(), "the corridor laid its way: " + corridor.marks().cells().keySet());
                var space = deck.space();
                for (Building building : Buildings.all(colony)) {
                    helper.assertValueEqual(building.anchor().realm(), deck.realm(),
                        "every module and connector is the ship's own: " + building.source());
                    for (BlockPos cell : building.cells()) {
                        BlockPos stored = space.storage(cell);
                        if (!level.getBlockState(stored).isAir()) {
                            helper.assertValueEqual(WorldSpaces.at(level, stored).realm(), deck.realm(),
                                "every block stays in the one ship: " + cell);
                        }
                    }
                }
                // The corridor runs from the new cabin's door to the old one's, cell after cell.
                BlockPos newDoor = second;
                BlockPos oldDoor = first;
                helper.assertTrue(level.getBlockState(space.storage(newDoor)).is(Blocks.SPRUCE_DOOR),
                    "the new cabin's door");
                helper.assertTrue(level.getBlockState(space.storage(oldDoor)).is(Blocks.SPRUCE_DOOR),
                    "the old cabin's door");
                helper.assertTrue(laid.stream().anyMatch(cell -> cell.distManhattan(newDoor.north()) <= 1),
                    "the corridor begins at the new door: " + laid);
                helper.assertTrue(laid.stream().anyMatch(cell -> cell.distManhattan(oldDoor.south()) <= 1),
                    "the corridor ends at the old door: " + laid);
                helper.assertTrue(raised[1].join().message().getString().contains("1"),
                    "one connector was laid: " + raised[1].join().message().getString());
                helper.assertTrue(level.getServer() != null && dev.ryanhcode.sable.api.sublevel.SubLevelContainer
                    .getContainer(level).getSubLevel(deck.ship().getUniqueId()) != null, "the ship is one sub-level");
                var readings = ShipChecks.all(colony, level);
                helper.assertValueEqual(readings.size(), 1, "one ship is read");
                var reading = readings.getFirst();
                helper.assertValueEqual(reading.modules().size(), 2, "both cabins are its modules");
                helper.assertTrue(reading.modules().stream().allMatch(ShipChecks.Module::reachable),
                    "both cabins can be walked to: " + reading.modules());
                helper.assertTrue(reading.modules().stream().allMatch(module -> module.unjoined().isEmpty()),
                    "both doors are joined: " + reading.modules());
                helper.assertTrue(reading.mass().filter(mass -> mass.kilograms() > 0).isPresent(),
                    "the ship is weighed: " + reading.mass());
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void aHelmClaimsTheEngineAlreadyAboard(GameTestHelper helper) {
        engineAndHelm(helper, false, new BlockPos(72, 100, 120));
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void anEngineJoinsTheHelmAlreadyAboard(GameTestHelper helper) {
        engineAndHelm(helper, true, new BlockPos(100, 100, 120));
    }

    private static void engineAndHelm(GameTestHelper helper, boolean helmFirst, BlockPos at) {
        var deck = SableShipyardGameTests.deck(helper, at, 6);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        BlockPos cockpitAt = deck.deck().offset(-2, 0, -1);
        BlockPos engineAt = deck.deck().offset(3, 0, 0);
        var first = helmFirst ? module(deck, colony, COCKPIT, cockpitAt, Direction.NORTH)
            : module(deck, colony, ENGINE, engineAt, Direction.SOUTH);
        CompletableFuture<Commissions.Said>[] second = new CompletableFuture[1];
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, first::isDone, "first module raised"))
            .thenExecute(() -> {
                helper.assertTrue(first.join().filed(), "first module stands: " + first.join().message());
                if (!helmFirst) {
                    var reading = ShipChecks.all(colony, level).getFirst();
                    helper.assertValueEqual(reading.modules().getFirst().unbound(),
                        built(colony, ENGINE).marks().cells().get("label:terminal"), "unbound terminal is said");
                }
                second[0] = helmFirst ? module(deck, colony, ENGINE, engineAt, Direction.SOUTH)
                    : module(deck, colony, COCKPIT, cockpitAt, Direction.NORTH);
            })
            .thenWaitUntil(AsyncWait.until(helper, () -> second[0] != null && second[0].isDone(),
                "second module raised"))
            .thenExecute(() -> {
                helper.assertTrue(second[0].join().filed(), "second module stands: " + second[0].join().message());
                Building cockpit = built(colony, COCKPIT);
                Building engine = built(colony, ENGINE);
                BlockPos helm = cockpit.marks().cells().get("label:helm").getFirst();
                BlockPos terminal = engine.marks().cells().get("label:terminal").getFirst();
                Typewriter writer = (Typewriter) level.getBlockEntity(deck.stored(helm));
                helper.assertValueEqual(writer.points(), List.of(deck.stored(terminal)),
                    "the helm drives the engine's own terminal");
                helper.assertTrue(Buildings.all(colony).stream().noneMatch(building ->
                    building.source().equals("pattern:folkways_vanilla:ship_redstone")), "no redstone line was laid");
                helper.assertTrue(ShipChecks.all(colony, level).getFirst().modules().stream()
                    .allMatch(module -> module.unbound().isEmpty()), "no terminal remains unbound");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void aDropPodBayJoinsTheCockpitAndItsWirelessHelm(GameTestHelper helper) {
        ResourceLocation bayId = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "ship_droppod");
        var deck = SableShipyardGameTests.deck(helper, new BlockPos(132, 100, 140), 10);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var helm = module(deck, colony, COCKPIT, deck.deck().offset(-4, 0, -3), Direction.NORTH);
        CompletableFuture<Commissions.Said>[] bay = new CompletableFuture[1];
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, helm::isDone, "cockpit raised"))
            .thenExecute(() -> {
                helper.assertTrue(helm.join().filed(), "cockpit built");
                bay[0] = module(deck, colony, bayId, deck.deck().offset(3, 0, 4), Direction.SOUTH);
            })
            .thenWaitUntil(AsyncWait.until(helper, () -> bay[0] != null && bay[0].isDone(), "bay raised"))
            .thenExecute(() -> {
                helper.assertTrue(bay[0].join().filed(), "drop pod bay built: " + bay[0].join().message());
                var room = built(colony, bayId);
                var cockpit = built(colony, COCKPIT);
                var gates = room.cells().stream().filter(cell -> io.github.izakyl.folkways.vanilla.droppod.DropPodLauncher.lower(
                    level.getBlockState(deck.stored(cell)))).toList();
                helper.assertValueEqual(gates.size(), 2, "two launch gates");
                helper.assertTrue(Buildings.all(colony).stream().anyMatch(building ->
                    building.source().equals("pattern:folkways_vanilla:ship_corridor")), "corridor connects the bay");
                helper.assertTrue(Buildings.all(colony).stream().noneMatch(building ->
                    building.source().equals("pattern:folkways_vanilla:ship_redstone")), "no redstone line was laid");
                BlockPos terminal = room.marks().cells().get("label:terminal").getFirst();
                BlockPos helmCell = cockpit.marks().cells().get("label:helm").getFirst();
                Typewriter writer = (Typewriter) level.getBlockEntity(deck.stored(helmCell));
                helper.assertValueEqual(writer.points(), List.of(deck.stored(terminal)), "helm links the launch terminal");
                var result = Linkage.analyze(level, List.of(deck.stored(terminal)));
                for (BlockPos gate : gates) {
                    helper.assertTrue(result.accepted().stream().anyMatch(mapping -> mapping.effect() == Linkage.Effect.pulse
                        && mapping.effector().equals(deck.at(gate))), "terminal reaches gate " + gate + "; accepted: " + result.accepted() + "; rejected: " + result.rejected() + "; rejection states: " + result.rejected().stream().map(r -> { var cell = deck.stored(r.position().cell()); return cell + " " + level.getBlockState(cell); }).toList());
                }
            }).thenSucceed();
    }

    /** Raises the modules one after another, each where and facing as given, and says how each went. */
    private static CompletableFuture<List<String>> raiseAll(SableShipyardGameTests.Deck deck, Colony colony,
            List<Object[]> modules) {
        CompletableFuture<List<String>> chain = CompletableFuture.completedFuture(new java.util.ArrayList<>());
        for (Object[] module : modules) {
            chain = chain.thenCompose(said -> module(deck, colony, (ResourceLocation) module[0],
                deck.deck().offset((BlockPos) module[1]), (Direction) module[2]).thenApply(result -> {
                    said.add(module[0] + ": " + result.filed() + " " + result.message().getString());
                    return said;
                }));
        }
        return chain;
    }

    private static void assertRaised(GameTestHelper helper, CompletableFuture<List<String>> raised, int count) {
        List<String> said = raised.join();
        helper.assertTrue(said.size() == count && said.stream().allMatch(line -> line.contains(": true")),
            "every module stands: " + said);
    }

    private static List<BlockPos> marked(Building building, String label) {
        return building.marks().cells().getOrDefault("label:" + label, List.of());
    }

    private static void assertHelmLinks(GameTestHelper helper, SableShipyardGameTests.Deck deck, Colony colony,
            Building module) {
        BlockPos helm = marked(built(colony, COCKPIT), "helm").getFirst();
        Typewriter writer = (Typewriter) deck.level().getBlockEntity(deck.stored(helm));
        for (BlockPos terminal : marked(module, "terminal")) {
            helper.assertTrue(writer.points().contains(deck.stored(terminal)),
                "the helm links terminal " + terminal + " of " + module.source() + ": " + writer.points());
        }
    }

    private static Linkage.Result analyze(SableShipyardGameTests.Deck deck, Building module) {
        return Linkage.analyze(deck.level(), marked(module, "terminal").stream().map(deck::stored).toList());
    }

    private static void assertReaches(GameTestHelper helper, SableShipyardGameTests.Deck deck, Linkage.Result result,
            BlockPos effector, Linkage.Effect effect) {
        helper.assertTrue(result.accepted().stream().anyMatch(mapping -> mapping.effect() == effect
                && mapping.effector().equals(deck.at(effector))),
            "a terminal reaches " + effect + " at " + effector + "; accepted: " + result.accepted() + "; rejected: "
                + result.rejected());
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 800)
    public static void aPowerRoomTurnsThePropellerTheHelmThrottles(GameTestHelper helper) {
        var deck = SableShipyardGameTests.deck(helper, new BlockPos(180, 100, 200), 12);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var raised = raiseAll(deck, colony, List.of(
            new Object[] {COCKPIT, new BlockPos(0, 0, -5), Direction.NORTH},
            new Object[] {POWER, new BlockPos(0, 0, 3), Direction.SOUTH},
            new Object[] {ENGINE, new BlockPos(0, 0, 10), Direction.SOUTH}));
        BlockPos[] bearing = new BlockPos[1];
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, raised::isDone, "modules raised"))
            .thenExecute(() -> {
                assertRaised(helper, raised, 3);
                Building power = built(colony, POWER);
                Building engine = built(colony, ENGINE);
                helper.assertValueEqual(marked(power, "socket:shaft").size(), 3, "the power room drives three walls");
                helper.assertTrue(Buildings.all(colony).stream().anyMatch(building ->
                    building.source().equals("pattern:folkways_vanilla:ship_shaft")), "a drive shaft joins the engine");
                helper.assertTrue(Buildings.all(colony).stream().anyMatch(building ->
                    building.source().equals("pattern:folkways_vanilla:ship_corridor")), "a corridor joins the rooms");
                assertHelmLinks(helper, deck, colony, engine);
                // Fuel through the hopper above the portable engine.
                BlockPos hopper = marked(power, "engine").getFirst().above();
                var fuel = (net.minecraft.world.level.block.entity.HopperBlockEntity) level.getBlockEntity(
                    deck.stored(hopper));
                fuel.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL_BLOCK, 4));
                bearing[0] = marked(engine, "propeller").getFirst();
            })
            .thenWaitUntil(() -> helper.assertTrue(bearing[0] != null
                && level.getBlockEntity(deck.stored(bearing[0])) instanceof
                    com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity turning
                && turning.isRunning(), "the propeller assembles and turns"))
            .thenExecute(() -> assertReaches(helper, deck, analyze(deck, built(colony, ENGINE)), bearing[0],
                Linkage.Effect.rpm_scale))
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void theHelmFiresTheLiftBalloonsBurner(GameTestHelper helper) {
        var deck = SableShipyardGameTests.deck(helper, new BlockPos(230, 100, 200), 8);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var raised = raiseAll(deck, colony, List.of(
            new Object[] {COCKPIT, new BlockPos(-3, 0, 0), Direction.NORTH},
            new Object[] {LIFT, new BlockPos(4, 0, -3), Direction.NORTH}));
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, raised::isDone, "modules raised"))
            .thenExecute(() -> {
                assertRaised(helper, raised, 2);
                Building lift = built(colony, LIFT);
                assertHelmLinks(helper, deck, colony, lift);
                BlockPos burner = marked(lift, "burner").getFirst();
                helper.assertValueEqual(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                    level.getBlockState(deck.stored(burner)).getBlock()).toString(), "aeronautics:adjustable_burner",
                    "a hot air burner stands");
                helper.assertTrue(marked(lift, "balloon").size() > 40, "an envelope closes over the burner");
                assertReaches(helper, deck, analyze(deck, lift), burner, Linkage.Effect.redstone);
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void theHelmBrakesAndSteersTheLandingGear(GameTestHelper helper) {
        var deck = SableShipyardGameTests.deck(helper, new BlockPos(280, 100, 200), 8);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var raised = raiseAll(deck, colony, List.of(
            new Object[] {COCKPIT, new BlockPos(0, 0, -2), Direction.NORTH},
            new Object[] {GEAR, new BlockPos(0, 0, 3), Direction.NORTH}));
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, raised::isDone, "modules raised"))
            .thenExecute(() -> {
                assertRaised(helper, raised, 2);
                Building gear = built(colony, GEAR);
                helper.assertValueEqual(marked(gear, "terminal").size(), 6, "each wheel brakes and steers both ways");
                assertHelmLinks(helper, deck, colony, gear);
                List<BlockPos> wheels = marked(gear, "wheel");
                helper.assertValueEqual(wheels.size(), 2, "two wheels");
                var result = analyze(deck, gear);
                for (BlockPos wheel : wheels) {
                    var mount = level.getBlockEntity(deck.stored(wheel));
                    helper.assertTrue(mount != null && mount.saveWithoutMetadata(level.registryAccess())
                        .getCompound("CurrentStack").getString("id").equals("offroad:tire"), "the mount holds a tire");
                    for (Linkage.Effect effect : List.of(Linkage.Effect.wheel_brake, Linkage.Effect.wheel_steer_left,
                            Linkage.Effect.wheel_steer_right)) {
                        assertReaches(helper, deck, result, wheel, effect);
                    }
                }
            }).thenSucceed();
    }
}
