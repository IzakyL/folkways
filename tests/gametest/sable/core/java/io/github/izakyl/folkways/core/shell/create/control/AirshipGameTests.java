package io.github.izakyl.folkways.core.shell.create.control;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity;
import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.ServerBalloon;
import dev.eriksonn.aeronautics.content.blocks.hot_air.hot_air_burner.HotAirBurnerBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.FacilityDefinition;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkage;
import io.github.izakyl.folkways.core.solve.control.AirshipPilot;
import io.github.izakyl.folkways.core.solve.control.CraftModel;
import io.github.izakyl.folkways.core.solve.control.CraftModel.Wrench;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.BlockLinks;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.shiproom.ShipRoomContent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Ships put together by hand: blocks set in the world, assembled by Sable and linked at a typewriter. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AirshipGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(AirshipGameTests.class);
    }

    /** A stone deck held still in the air, with whatever was set on it. */
    public record Deck(ServerLevel level, ServerSubLevel ship, WorldSpaces.Frame space, Realm.Frame realm,
                       BlockPos deck, Runnable castOff) {

        /** The storage cell of a cell in the deck's own frame. */
        public BlockPos stored(BlockPos local) {
            return space.storage(local);
        }

        public WorldPos at(BlockPos local) {
            return new WorldPos(realm, local);
        }
    }

    public static Deck deck(GameTestHelper helper, BlockPos centre, int half) {
        return deck(helper, centre, half, Map.of());
    }

    // Sable's physics uses float positions; keep the deck near the origin rather than at the test's own spot.
    static Deck deck(GameTestHelper helper, BlockPos centre, int half, Map<BlockPos, String> fittings) {
        ServerLevel level = helper.getLevel();
        for (int x = (centre.getX() - half - 2) >> 4; x <= (centre.getX() + half + 2) >> 4; x++) {
            for (int z = (centre.getZ() - half - 2) >> 4; z <= (centre.getZ() + half + 2) >> 4; z++) {
                int cx = x;
                int cz = z;
                if (level.setChunkForced(cx, cz, true)) {
                    Cleanup.on(helper, () -> level.setChunkForced(cx, cz, false));
                }
            }
        }
        List<BlockPos> blocks = new ArrayList<>();
        for (BlockPos floor : BlockPos.betweenClosed(centre.offset(-half, -1, -half), centre.offset(half, -1, half))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            blocks.add(floor.immutable());
        }
        fittings.forEach((offset, state) -> {
            BlockPos at = centre.offset(offset);
            level.setBlockAndUpdate(at, state(state));
            if (level.getBlockEntity(at) instanceof RedstoneLinkBlockEntity receiver) {
                // Create builds a receiver's link behaviour on its first read.
                receiver.readClient(new CompoundTag(), level.registryAccess());
            }
            blocks.add(at);
        });
        var ship = SubLevelAssemblyHelper.assembleBlocks(level, centre.below(), blocks, BoundingBox3i.from(blocks));
        var physics = SubLevelPhysicsSystem.require(level);
        physics.updatePose(ship);
        physics.getPipeline().resetVelocity(ship);
        var center = ship.getPlot().getCenterBlock();
        var localAnchor = new Vector3d(center.getX() + .5, center.getY() + .5, center.getZ() + .5);
        var fixed = physics.getPipeline().addConstraint(ship, null, new FixedConstraintConfiguration(localAnchor,
            ship.logicalPose().transformPosition(new Vector3d(localAnchor)),
            new Quaterniond(ship.logicalPose().orientation()).conjugate()));
        Cleanup.on(helper, () -> {
            var container = SubLevelContainer.getContainer(level);
            if (container.getSubLevel(ship.getUniqueId()) == ship) {
                if (fixed.isValid()) {
                    fixed.remove();
                }
                container.removeSubLevel(ship, SubLevelRemovalReason.REMOVED);
            }
        });
        var space = WorldSpaces.frame(level, ship.getUniqueId()).orElseThrow();
        BlockPos deck = BlockPos.containing(space.toLocal(Vec3.atCenterOf(centre)));
        return new Deck(level, ship, space, new Realm.Frame(ship.getUniqueId()), deck, fixed::remove);
    }

    /** Isolate guidance from engine spool and redstone by applying the allocated forces to a free Sable body. */
    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void autopilotBrakesAndHovers(GameTestHelper helper) {
        Deck deck = deck(helper, new BlockPos(380, 140, 320), 1);
        var ship = deck.ship();
        var pose = ship.logicalPose();
        var mass = ship.getMassTracker();
        double weight = mass.getMass() * DimensionPhysicsData.getGravity(deck.level(), pose.position()).length();
        List<Wrench> drives = List.of(new Wrench(new Vec3(0, weight * 1.5, 0), Vec3.ZERO),
            new Wrench(new Vec3(weight, 0, 0), Vec3.ZERO), new Wrench(new Vec3(-weight, 0, 0), Vec3.ZERO));
        var pilot = new AirshipPilot(mass.getMass(), new Matrix3d(mass.getInertiaTensor()), new Vec3(0, 0, 1), drives);
        Vec3 destination = CraftModel.vector(pose.position()).add(4, 1, 0);
        var target = new AirshipPilot.Target(destination, false, 0);
        Vec3[] last = {CraftModel.vector(pose.position())};
        helper.startSequence().thenExecute(deck.castOff()).thenExecuteFor(300, () -> {
            var body = RigidBodyHandle.of(ship);
            var state = new CraftModel.State(CraftModel.vector(pose.position()), new Quaterniond(pose.orientation()),
                CraftModel.vector(body.getLinearVelocity()), Vec3.ZERO);
            Vec3 gravity = CraftModel.vector(DimensionPhysicsData.getGravity(deck.level(), pose.position()));
            last[0] = state.position();
            double[] fractions = pilot.step(state, target, gravity);
            Vec3 force = Vec3.ZERO;
            for (int i = 0; i < fractions.length; i++) {
                force = force.add(drives.get(i).force().scale(fractions[i]));
            }
            body.applyLinearImpulse(CraftModel.joml(force.scale(.05)));
        }).thenExecute(() -> {
            Vec3 actual = CraftModel.vector(pose.position());
            helper.assertTrue(actual.distanceTo(destination) < .25, "near " + destination + " at " + actual);
            helper.assertTrue(actual.distanceTo(last[0]) * 20 < .2, "settled at target");
        }).thenSucceed();
    }

    private static BlockState state(String text) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState();
        } catch (CommandSyntaxException malformed) {
            throw new IllegalArgumentException(text, malformed);
        }
    }

    private static final BlockPos HELM = BlockPos.ZERO;

    private static Map<BlockPos, String> helm() {
        Map<BlockPos, String> fittings = new LinkedHashMap<>();
        fittings.put(HELM, "folkways_core:anonymous_typewriter[facing=south]");
        fittings.put(HELM.south(), "create:brown_seat");
        return fittings;
    }

    private static boolean hot(int x, int y, int z) {
        int dx = Math.abs(x);
        int dz = Math.abs(z);
        return y >= 3 && y < 7 ? dx <= 2 && dz <= 2 && dx + dz < 4 : y == 7 && dx <= 1 && dz <= 1;
    }

    /** A burner under a small envelope, open below; its receiver stands east of it. */
    private static void balloon(Map<BlockPos, String> fittings, BlockPos burner) {
        for (BlockPos cell : BlockPos.betweenClosed(-3, 3, -3, 3, 8, 3)) {
            int x = cell.getX();
            int y = cell.getY();
            int z = cell.getZ();
            if (!hot(x, y, z) && (hot(x + 1, y, z) || hot(x - 1, y, z) || hot(x, y, z + 1) || hot(x, y, z - 1)
                    || hot(x, y - 1, z))) {
                fittings.put(burner.offset(cell), "aeronautics:white_envelope");
            }
        }
        for (int y = 0; y < 3; y++) {
            fittings.put(burner.offset(-3, y, 1), "minecraft:oak_log");
            fittings.put(burner.offset(3, y, 1), "minecraft:oak_log");
        }
        fittings.put(burner, "aeronautics:adjustable_burner[powered=false,variant=fire]");
        fittings.put(burner.east(), "create:redstone_link[facing=east,receiver=true,powered=false]");
    }

    /** A motor driving a pusher propeller through a clutch, whose receiver stands east of it. */
    private static void propeller(Map<BlockPos, String> fittings, BlockPos motor) {
        for (int y = 1; y <= motor.getY(); y++) {
            fittings.put(motor.below(y), "create:brass_casing");
        }
        fittings.put(motor, "create:creative_motor[facing=south]");
        fittings.put(motor.south(), "create:clutch[axis=z,powered=false]");
        fittings.put(motor.south().east(), "create:redstone_link[facing=east,receiver=true,powered=false]");
        fittings.put(motor.south(2), "aeronautics:propeller_bearing[facing=south]");
        BlockPos hub = motor.south(3);
        fittings.put(hub, "create:brass_casing");
        for (int i = 1; i <= 2; i++) {
            for (BlockPos blade : List.of(hub.above(i), hub.below(i), hub.east(i), hub.west(i))) {
                fittings.put(blade, "create:white_sail[facing=south]");
            }
        }
    }

    private static Colony crew(GameTestHelper helper, Deck deck) {
        Colony colony = Colonies.mint(deck.level().getServer());
        Cleanup.on(helper, colony::raze);
        colony.hold(ResourceLocation.fromNamespaceAndPath("folkways_core", "test/aboard"),
            new Claimed.Block(deck.at(deck.deck().north()))).orElseThrow();
        return colony;
    }

    private static Typewriter writer(Deck deck) {
        return (Typewriter) deck.level().getBlockEntity(deck.stored(deck.deck().offset(HELM)));
    }

    private static void link(GameTestHelper helper, Deck deck, List<BlockPos> offsets) {
        var linker = BlockLinks.linker().orElseThrow();
        var hub = writer(deck).getBlockPos();
        var targets = offsets.stream().map(offset -> deck.stored(deck.deck().offset(offset))).toList();
        for (BlockPos target : targets) {
            helper.assertTrue(linker.refusal(deck.level(), hub, target).isEmpty(),
                "can link " + target + ": " + linker.refusal(deck.level(), hub, target));
        }
        linker.link(deck.level(), hub, targets);
        helper.assertValueEqual(Set.copyOf(linker.links(deck.level(), hub).orElseThrow()), Set.copyOf(targets),
            "the typewriter is linked to every control");
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 300)
    public static void linkedStationsAreCardsOfTheColonyAboard(GameTestHelper helper) {
        var fittings = helm();
        List<BlockPos> racks = List.of(new BlockPos(2, 2, 0), new BlockPos(2, 2, 2));
        racks.forEach(rack -> fittings.put(rack, BuiltInRegistries.BLOCK.getKey(ShipRoomContent.BOMB_RACK.get()).toString()));
        Deck deck = deck(helper, new BlockPos(40, 100, 40), 3, fittings);
        Colony stranger = Colonies.mint(deck.level().getServer());
        Cleanup.on(helper, stranger::raze);
        Colony colony = crew(helper, deck);
        Set<WorldPos> cells = racks.stream().map(rack -> deck.at(deck.deck().offset(rack))).collect(Collectors.toSet());
        helper.startSequence().thenWaitUntil(() -> link(helper, deck, racks)).thenWaitUntil(() ->
            helper.assertValueEqual(cards(colony), cells, "each linked rack has a card")
        ).thenExecute(() -> {
            helper.assertTrue(cards(stranger).isEmpty(), "a colony with nothing aboard has no cards");
            BlockLinks.linker().orElseThrow().link(deck.level(), writer(deck).getBlockPos(), List.of());
        }).thenWaitUntil(() -> helper.assertTrue(cards(colony).isEmpty(), "unlinked racks lose their cards"))
            .thenSucceed();
    }

    private static Set<WorldPos> cards(Colony colony) {
        return DefinedFacilities.of(colony).orElseThrow().facilities().stream().map(FacilityDefinition::anchor)
            .collect(Collectors.toSet());
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 300)
    public static void statePathLinksTerminalsAboard(GameTestHelper helper) {
        var fittings = helm();
        List<BlockPos> receivers = List.of(new BlockPos(2, 0, 0), new BlockPos(2, 0, 2));
        receivers.forEach(at -> fittings.put(at, "create:redstone_link[facing=up,receiver=true,powered=false]"));
        Deck deck = deck(helper, new BlockPos(72, 100, 40), 3, fittings);
        Colony colony = crew(helper, deck);
        var cells = receivers.stream().map(at -> deck.deck().offset(at)).toList();
        BlockPos hub = deck.deck().offset(HELM);
        String path = "blocks/" + StateRegistry.segment(deck.realm().key()) + "/" + hub.getX() + "," + hub.getY() + ","
            + hub.getZ() + "/links";
        var context = new StateContext(colony, new Actor.Building(UUID.randomUUID()), Scope.COLONY);
        var linker = BlockLinks.linker().orElseThrow();
        helper.startSequence().thenWaitUntil(() -> cells.forEach(cell -> helper.assertTrue(
            linker.refusal(deck.level(), deck.stored(hub), deck.stored(cell)).isEmpty(), "receiver ready at " + cell)))
            .thenExecute(() -> {
                var links = new com.google.gson.JsonArray();
                cells.forEach(cell -> links.add(cell.getX() + "," + cell.getY() + "," + cell.getZ()));
                write(context, path, links);
                helper.assertValueEqual(Set.copyOf(writer(deck).points()),
                    cells.stream().map(deck::stored).collect(Collectors.toSet()), "both terminals bound");
                helper.assertValueEqual(StateRegistry.STATES.snapshot(context, false).get(path).getAsJsonArray().size(),
                    2, "the snapshot lists both links");
                write(context, path, new com.google.gson.JsonArray());
                helper.assertTrue(writer(deck).points().isEmpty(), "the typewriter lets both go");
                cells.forEach(cell -> helper.assertTrue(deck.level().getBlockState(deck.stored(cell)).getBlock()
                    instanceof RedstoneLinkBlock, "the terminal is a receiver again at " + cell));
            }).thenSucceed();
    }

    private static void write(StateContext context, String path, com.google.gson.JsonElement value) {
        var operation = StateRegistry.STATES.operation(context, path, value);
        StateRegistry.STATES.operations().prepare(context, operation.name(), operation.arguments()).apply().get().join();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void aResidentFliesALinkedShipFromItsHelm(GameTestHelper helper) {
        var fittings = helm();
        BlockPos burner = new BlockPos(5, 0, 0);
        balloon(fittings, burner);
        Deck deck = deck(helper, new BlockPos(240, 100, 320), 9, fittings);
        Colony colony = crew(helper, deck);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(
            deck.level().isPositionEntityTicking(new BlockPos(240, 100, 320)), "a resident can board")
        ).thenWaitUntil(() -> link(helper, deck, List.of(burner.east()))).thenWaitUntil(() ->
            helper.assertTrue(DefinedFacilities.of(colony).orElseThrow().runtime(writer(deck).id()).isPresent(),
                "the linked helm has a card")
        ).thenExecute(() -> {
            HelmFixture.checkSingleDrive(helper, writer(deck));
            HelmFixture.checkOrders(helper, colony, writer(deck));
        }).thenWaitUntil(() -> HelmFixture.checkStaffed(helper, colony, writer(deck)))
            .thenWaitUntil(() -> HelmFixture.checkRelease(helper, colony, writer(deck))).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void theHelmAllocatesLiftOverFourGasCellsAndTwoPropellers(GameTestHelper helper) {
        var fittings = helm();
        List<BlockPos> burners = List.of(new BlockPos(-5, 0, -5), new BlockPos(5, 0, -5), new BlockPos(-5, 0, 5),
            new BlockPos(5, 0, 5));
        List<BlockPos> motors = List.of(new BlockPos(-5, 3, 10), new BlockPos(5, 3, 10));
        burners.forEach(at -> balloon(fittings, at));
        motors.forEach(at -> propeller(fittings, at));
        Deck deck = deck(helper, new BlockPos(480, 100, 320), 14, fittings);
        ServerLevel level = deck.level();
        List<BlockPos> controls = new ArrayList<>();
        burners.forEach(at -> controls.add(at.east()));
        motors.forEach(at -> controls.add(at.south().east()));
        helper.startSequence().thenWaitUntil(() -> link(helper, deck, controls)).thenWaitUntil(() -> {
            for (BlockPos motor : motors) {
                helper.assertTrue(level.getBlockEntity(deck.stored(deck.deck().offset(motor.south(2)))) instanceof
                    MechanicalBearingBlockEntity bearing && bearing.isRunning(), "propeller turns at " + motor);
            }
        }).thenExecute(() -> {
            var linkage = Linkage.analyze(level, writer(deck).points());
            for (BlockPos motor : motors) {
                var bearing = deck.at(deck.deck().offset(motor.south(2)));
                helper.assertTrue(linkage.accepted().stream().anyMatch(mapping -> mapping.effect()
                    == Linkage.Effect.rpm_scale && mapping.effector().equals(bearing)), "helm reaches propeller: " + linkage);
            }
            Set<ServerBalloon> gas = new HashSet<>();
            for (BlockPos at : burners) {
                var burner = (HotAirBurnerBlockEntity) level.getBlockEntity(deck.stored(deck.deck().offset(at)));
                // As in HelmFlight, survey idle burners without firing them.
                if (burner.getBalloon() == null) {
                    burner.tickBalloonLogic();
                }
                helper.assertTrue(burner.getBalloon() instanceof ServerBalloon cell && cell.getCapacity() > 0,
                    "a gas cell over " + at);
                gas.add((ServerBalloon) burner.getBalloon());
            }
            helper.assertValueEqual(gas.size(), 4, "four independent gas cells");
            HelmFixture.checkHoverAllocation(helper, writer(deck));
        }).thenSucceed();
    }
}
