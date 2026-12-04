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
    private static final ResourceLocation LAMP = ResourceLocation.fromNamespaceAndPath("folkways_core",
        "test/ship_lamp");
    private static final String LAMP_SOURCE = """
        def draw(site):
            return [blocks("lamp", {point(0, 0, 0): "minecraft:redstone_lamp"}, labels = ["socket:redstone"])]
        """;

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
    public static void aCockpitIsWiredToItsShipAndLinkedToItsHelm(GameTestHelper helper) {
        var deck = SableShipyardGameTests.deck(helper, new BlockPos(72, 100, 120), 6);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        BlockPos lamp = deck.deck().offset(3, 0, 0);
        Pattern lampPattern = Pattern.inline(LAMP, LAMP_SOURCE);
        Chosen settings = Chosen.load(lampPattern.knobs(), new CompoundTag());
        CompletableFuture<Commissions.Said>[] cockpit = new CompletableFuture[1];
        var engine = Rounds.drawOnce(level, lampPattern, new Hint.Zone(deck.stored(lamp), deck.stored(lamp)), settings,
                Direction.NORTH)
            .thenCompose(once -> {
                var drafted = (Rounds.Once.Drafted) once;
                CompoundTag saved = settings.save();
                saved.putString(BuildingScripts.INLINE_SOURCE, LAMP_SOURCE);
                return BuildPackets.raised(level, presence(colony), drafted.blueprint(), drafted.corner(),
                    "pattern:" + LAMP, saved, Direction.NORTH, drafted.marks(), Optional.empty());
            });
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, engine::isDone, "the engine's lamp raised"))
            .thenExecute(() -> {
                helper.assertTrue(engine.join().filed(), "the lamp stands: " + engine.join().message());
                cockpit[0] = module(deck, colony, COCKPIT, deck.deck().offset(-2, 0, -1), Direction.NORTH);
            })
            .thenWaitUntil(AsyncWait.until(helper, () -> cockpit[0] != null && cockpit[0].isDone(),
                "cockpit raised"))
            .thenExecute(() -> {
                helper.assertTrue(cockpit[0].join().filed(), "the cockpit stands: " + cockpit[0].join().message());
                Building built = built(colony, COCKPIT);
                helper.assertTrue(built.problems().isEmpty(), "on_built ran cleanly: " + built.problems());
                var space = deck.space();
                BlockPos helm = built.marks().cells().get("label:helm").getFirst();
                BlockPos terminal = built.marks().cells().get("label:socket:control").getFirst();
                Typewriter writer = (Typewriter) level.getBlockEntity(space.storage(helm));
                helper.assertValueEqual(writer.points(), List.of(space.storage(terminal)),
                    "the helm drives the cockpit's terminal: ledger " + built.ledger() + " helm " + helm
                        + " terminal " + terminal + " cells " + built.marks().cells().keySet());
                Building line = built(colony, ResourceLocation.fromNamespaceAndPath("folkways_vanilla",
                    "ship_redstone"));
                helper.assertTrue(!line.marks().cells().getOrDefault("label:redstone", List.of()).isEmpty(),
                    "a redstone line was laid");
                var result = Linkage.analyze(level, List.of(space.storage(terminal)));
                helper.assertTrue(result.accepted().stream().anyMatch(mapping -> mapping.effect()
                        == Linkage.Effect.redstone && mapping.effector().equals(deck.at(lamp))),
                    "the terminal drives the engine's lamp: " + result.accepted().stream()
                        .map(mapping -> mapping.effector() + " " + mapping.effect()).toList()
                        + " rejected " + result.rejected());
                helper.assertTrue(result.rejected().isEmpty(), "nothing on the line is rejected: "
                    + result.rejected());
                var reading = ShipChecks.all(colony, level).getFirst();
                helper.assertTrue(reading.refused().isEmpty(), "the card shows no refused control: "
                    + reading.refused());
                var cockpitModule = reading.modules().stream().filter(module -> module.building().equals(built.id()))
                    .findFirst().orElseThrow();
                helper.assertTrue(cockpitModule.unjoined().stream().allMatch(socket -> socket.type().equals("walk")),
                    "only the cockpit's door is left unjoined, with nothing aboard to walk to: "
                        + cockpitModule.unjoined());
                helper.assertTrue(cockpitModule.unjoined().stream().anyMatch(socket -> socket.type().equals("walk")),
                    "the lone door is said: " + cockpitModule.unjoined());
            }).thenSucceed();
    }
    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void aDropPodBayJoinsTheCockpitAndItsRedstoneTerminal(GameTestHelper helper) {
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
                helper.assertTrue(Buildings.all(colony).stream().anyMatch(building ->
                    building.source().equals("pattern:folkways_vanilla:ship_redstone")), "ship redstone joins the terminal");
                BlockPos terminal = cockpit.marks().cells().get("label:socket:control").getFirst();
                var result = Linkage.analyze(level, List.of(deck.stored(terminal)));
                for (BlockPos gate : gates) {
                    helper.assertTrue(result.accepted().stream().anyMatch(mapping -> mapping.effect() == Linkage.Effect.pulse
                        && mapping.effector().equals(deck.at(gate))), "terminal reaches gate " + gate + "; accepted: " + result.accepted() + "; rejected: " + result.rejected() + "; rejection states: " + result.rejected().stream().map(r -> { var cell = deck.stored(r.position().cell()); return cell + " " + level.getBlockState(cell); }).toList());
                }
            }).thenSucceed();
    }
}
