package io.github.izakyl.folkways.core.build;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import io.github.izakyl.folkways.core.solve.control.AirshipPilot;
import io.github.izakyl.folkways.core.solve.control.CraftModel;
import io.github.izakyl.folkways.core.solve.control.CraftModel.Wrench;
import org.joml.Matrix3d;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity;
import io.github.izakyl.folkways.core.shell.create.control.Terminal;
import io.github.izakyl.folkways.core.shell.create.control.Typewriter;
import io.github.izakyl.folkways.core.world.api.BlockLinks;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.Shipyards;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SableShipyardGameTests {

    private static final ResourceLocation PATTERN = ResourceLocation.fromNamespaceAndPath("folkways_core", "test/deckhouse");
    private static final String SOURCE = """
        def draw(site):
            return [part("base", site.zone, ["minecraft:cobblestone"], labels = ["floor"]),
                    part("column", site.zone.at(y = 1), ["minecraft:cobblestone"], labels = ["post"])]
        """;

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SableShipyardGameTests.class);
    }

    /** A stone deck held still in the air, as a moored ship would be. */
    record Deck(ServerLevel level, ServerSubLevel ship, WorldSpaces.Frame space, Realm.Frame realm, BlockPos deck,
                Runnable castOff) {

        /** The storage cell of a cell in the deck's own frame. */
        BlockPos stored(BlockPos local) {
            return space.storage(local);
        }

        WorldPos at(BlockPos local) {
            return new WorldPos(realm, local);
        }
    }

    // Sable's physics uses float positions; keep the deck near the origin rather than at the test's own spot.
    static Deck deck(GameTestHelper helper, BlockPos centre, int half) {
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

    private static Set<BlockPos> cells(BlockPos anchor) {
        var cells = new HashSet<BlockPos>();
        for (int y = 0; y < 2; y++) {
            cells.addAll(Set.of(anchor.above(y), anchor.above(y).east(), anchor.above(y).south(),
                anchor.above(y).east().south()));
        }
        return cells;
    }

    private static BuildPresence presence(Colony colony) {
        return colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
    }

    private static Worker worker(ServerLevel level, Vec3 feet) {
        Mob body = EntityType.PIG.create(level);
        body.setPos(feet);
        SimpleContainer pack = new SimpleContainer(new ItemStack(Items.COBBLESTONE, 64));
        return TestWorker.of(body, new Resident(body.getUUID(), ResourceLocation.withDefaultNamespace("pig")), pack)
            .spill(stack -> { });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 300)
    public static void creativePrintingRaisesIntoAFrame(GameTestHelper helper) {
        Deck deck = deck(helper, new BlockPos(40, 100, 40), 3);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        BlockPos anchor = deck.deck();
        BlockPos stored = deck.stored(anchor);
        Pattern pattern = Pattern.inline(PATTERN, SOURCE);
        Chosen settings = Chosen.load(pattern.knobs(), new CompoundTag());
        var raised = Rounds.drawOnce(level, pattern, new Hint.Zone(stored, stored.east().south()), settings,
                Direction.NORTH)
            .thenCompose(once -> {
                helper.assertTrue(once instanceof Rounds.Once.Drafted, "the deckhouse is drawn over the deck: " + once);
                var drafted = (Rounds.Once.Drafted) once;
                return BuildPackets.raised(level, presence(colony), drafted.blueprint(), drafted.corner(),
                    "pattern:" + PATTERN, settings.save(), Direction.NORTH, drafted.marks(), Optional.empty());
            });
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, raised::isDone, "deckhouse raised"))
            .thenExecute(() -> {
                helper.assertTrue(raised.join().filed(), "creative raise succeeded: " + raised.join().message());
                for (BlockPos cell : cells(anchor)) {
                    helper.assertTrue(level.getBlockState(deck.stored(cell)).is(Blocks.COBBLESTONE),
                        "the deck holds the printed block at " + cell);
                }
                var record = Buildings.all(colony).getFirst();
                helper.assertValueEqual(record.anchor(), deck.at(anchor), "the record stands in the deck's frame");
                helper.assertValueEqual(Set.copyOf(record.cells()), cells(anchor), "cells are the deck's own");
                helper.assertValueEqual(Set.copyOf(record.marks().cells().get("label:post")),
                    Set.of(anchor.above(), anchor.above().east(), anchor.above().south(),
                        anchor.above().east().south()), "marks are the deck's own");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void residentsBuildAnOrderInAFrame(GameTestHelper helper) {
        Deck deck = deck(helper, new BlockPos(72, 100, 40), 3);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        BlockPos chest = deck.deck().west(2);
        level.setBlockAndUpdate(deck.stored(chest), Blocks.CHEST.defaultBlockState());
        colony.hold(PATTERN, new Claimed.Block(deck.at(chest))).orElseThrow();
        BlockPos anchor = deck.deck();
        BlockPos stored = deck.stored(anchor);
        Pattern pattern = Pattern.inline(PATTERN, SOURCE);
        Chosen settings = Chosen.load(pattern.knobs(), new CompoundTag());
        var filed = Commissions.file(level, presence(colony), pattern, new Hint.Zone(stored, stored.east().south()),
            settings, Direction.NORTH, "Deckhouse", Optional.empty(), "", Optional.of(SOURCE));
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, filed::isDone, "deckhouse filed"))
            .thenExecute(() -> helper.assertTrue(filed.join().filed(), "filed: " + filed.join().message()))
            .thenWaitUntil(() -> {
                var order = order(colony, level);
                helper.assertValueEqual(order.anchor(), deck.at(anchor), "the order is anchored in the deck's frame");
                helper.assertTrue(FiledOrderRig.ready(colony, level, order.id()), "the site opens");
            }).thenExecute(() -> {
                var order = order(colony, level);
                Worker worker = worker(level, WorldSpaces.world(level, deck.at(anchor.west())).orElseThrow());
                try {
                    FiledOrderRig.work(helper, colony, order.id(), worker);
                } finally {
                    worker.body().discard();
                }
                for (BlockPos cell : cells(anchor)) {
                    helper.assertTrue(level.getBlockState(deck.stored(cell)).is(Blocks.COBBLESTONE),
                        "the deck holds the laid block at " + cell);
                }
                var record = Buildings.all(colony).getFirst();
                helper.assertValueEqual(record.anchor(), deck.at(anchor), "the record stands in the deck's frame");
                helper.assertValueEqual(Set.copyOf(record.cells()), cells(anchor), "cells are the deck's own");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void aRealResidentBuildsOnAShip(GameTestHelper helper) {
        Deck deck = deck(helper, new BlockPos(104, 100, 40), 3);
        // A freshly forced chunk takes a few ticks before entities placed in it are tracked.
        BlockPos centre = new BlockPos(104, 100, 40);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(deck.level().isPositionEntityTicking(centre),
            "the deck's chunk ticks entities")).thenExecute(() -> buildAboard(helper, deck));
    }

    private static void buildAboard(GameTestHelper helper, Deck deck) {
        ServerLevel level = deck.level();
        BlockPos at = deck.deck();
        Map<BlockPos, BlockState> local = new LinkedHashMap<>();
        for (int y = 0; y < 4; y++) {
            local.put(at.offset(2, y, 0), Blocks.STONE.defaultBlockState());
        }
        local.put(at.offset(2, 0, 1), Blocks.STONE.defaultBlockState());
        local.put(at.offset(2, 0, -1), Blocks.STONE.defaultBlockState());

        var body = PersonBody.RESIDENT.get().create(level);
        body.setPos(WorldSpaces.world(level, deck.at(at.west(2)))
            .orElseThrow(() -> new AssertionError("the deck stands in the level")).add(0, .02, 0));
        body.setOnGround(true);
        body.pack().setItem(0, new ItemStack(Items.STONE, 64));
        body.pack().setItem(1, new ItemStack(Items.SCAFFOLDING, 16));
        helper.assertTrue(level.addFreshEntity(body), "the resident is spawned at " + body.position());
        Colony colony = Colonies.mint(level.getServer());
        colony.hold(PersonContent.ID, Claimed.Entity.of(body))
            .orElseThrow(() -> new AssertionError("the resident joins the colony: found=" + level.getEntity(body.getUUID())
                + " removed=" + body.isRemoved() + " added=" + body.isAddedToLevel() + " at " + body.position()
                + " chunk=" + level.isPositionEntityTicking(body.blockPosition())));
        body.joinColony(colony.id());
        colony.entered(body);
        LaborFixture labor = new LaborFixture(colony, level);
        Set<UUID> asked = new HashSet<>();
        Set<UUID> ended = new HashSet<>();
        BuildSite.Asks asks = new BuildSite.Asks() {
            @Override
            public Optional<Colony> colony() {
                return Optional.of(colony);
            }

            @Override
            public void submit(ResourceKey<Level> dimension, Grown work, BiConsumer<UUID, Ending> heard) {
                work.nodes().forEach(node -> asked.add(node.id()));
                colony.submit(BuildContent.ID, dimension, work, (node, how) -> {
                    ended.add(node);
                    heard.accept(node, how);
                });
            }

            @Override
            public void withdraw(UUID node) {
                ended.add(node);
                colony.withdraw(BuildContent.ID, node);
            }
        };
        BuildTarget target = new BuildTarget(deck.realm(), local).in(level);
        BuildSite site = new BuildSite(UUID.randomUUID(), asks, target, new TemporaryScaffolds(() -> { }));
        site.start(level, Set.of());
        Cleanup.on(helper, () -> {
            site.close();
            labor.close();
            body.discard();
            colony.raze();
        });
        helper.onEachTick(() -> {
            site.tick(level);
            labor.tick();
        });
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(site.complete() && ended.containsAll(asked),
                "the resident finishes the ship's site: " + site.refusals() + " at " + WorldSpaces.at(body)
                    + ", left " + site.left()))
            .thenExecute(() -> {
                local.forEach((cell, state) -> helper.assertValueEqual(level.getBlockState(deck.stored(cell)), state,
                    "the ship holds the laid block at " + cell));
                helper.assertValueEqual(WorldSpaces.at(body).realm(), deck.realm(), "the resident is still aboard");
                helper.assertTrue(BlockPos.betweenClosedStream(at.offset(-3, 0, -3), at.offset(3, 5, 3)).noneMatch(cell ->
                    level.getBlockState(deck.stored(cell)).is(Blocks.SCAFFOLDING)), "no scaffold is left aboard");
                helper.assertTrue(SubLevelContainer.getContainer(level).getSubLevel(deck.ship().getUniqueId()) != null,
                    "the ship is still one sub-level");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void aDrawingIsBuiltAsANewShip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos corner = new BlockPos(136, 102, 40);
        forceAround(helper, corner, 4);
        for (BlockPos ground : BlockPos.betweenClosed(corner.offset(-2, -3, -2), corner.offset(3, -3, 3))) {
            level.setBlockAndUpdate(ground, Blocks.STONE.defaultBlockState());
        }
        Colony colony = Colonies.mint(level.getServer());
        BlockPos chest = corner.offset(-2, -2, 0);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        colony.hold(PATTERN, new Claimed.Block(WorldPos.of(level, chest))).orElseThrow();
        BuildPresence presence = presence(colony);
        Pattern pattern = Pattern.inline(PATTERN, SOURCE);
        Chosen settings = Chosen.load(pattern.knobs(), new CompoundTag());
        var filed = Commissions.file(level, presence, pattern, new Hint.Zone(corner, corner.east().south()), settings,
            Direction.NORTH, "Hull", Optional.empty(), "", Optional.of(SOURCE), true, Hull.NEW);
        UUID[] ship = {null};
        Cleanup.on(helper, () -> {
            colony.raze();
            var container = SubLevelContainer.getContainer(level);
            if (ship[0] != null && container.getSubLevel(ship[0]) != null) {
                Shipyards.release(level.getServer(), ship[0]);
                container.removeSubLevel(container.getSubLevel(ship[0]), SubLevelRemovalReason.REMOVED);
            }
        });
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, filed::isDone, "hull filed"))
            .thenExecute(() -> {
                helper.assertTrue(filed.join().filed(), "filed: " + filed.join().message());
                var order = order(colony, level);
                helper.assertTrue(order.anchor().realm() instanceof Realm.Frame, "the order stands in a new ship");
                ship[0] = ((Realm.Frame) order.anchor().realm()).structure();
                helper.assertTrue(presence.moored(ship[0]), "the colony moors the ship it laid");
            })
            .thenIdle(40)
            .thenExecute(() -> {
                var space = WorldSpaces.frame(level, ship[0]);
                helper.assertTrue(space.isPresent(), "the empty ship outlasts its first ticks");
                Vec3 origin = space.get().toWorld(Vec3.ZERO);
                helper.assertTrue(origin.distanceTo(Vec3.atLowerCornerOf(corner)) < 0.05,
                    "the moored ship stands where it was laid: " + origin);
            })
            .thenWaitUntil(() -> helper.assertTrue(FiledOrderRig.ready(colony, level, order(colony, level).id()),
                "the site opens"))
            .thenExecute(() -> {
                var order = order(colony, level);
                Worker worker = worker(level, Vec3.atBottomCenterOf(corner.west(2)));
                try {
                    FiledOrderRig.work(helper, colony, order.id(), worker);
                } finally {
                    worker.body().discard();
                }
            })
            .thenIdle(40)
            .thenExecute(() -> {
                var space = WorldSpaces.frame(level, ship[0]).orElseThrow(() -> new AssertionError("the ship stands"));
                for (BlockPos cell : cells(BlockPos.ZERO)) {
                    BlockPos stored = space.storage(cell);
                    helper.assertTrue(level.getBlockState(stored).is(Blocks.COBBLESTONE), "the ship holds " + cell);
                    helper.assertValueEqual(WorldSpaces.at(level, stored), new WorldPos(new Realm.Frame(ship[0]), cell),
                        "every block stays in the one ship");
                }
                var record = Buildings.all(colony).getFirst();
                helper.assertValueEqual(record.anchor(), new WorldPos(new Realm.Frame(ship[0]), BlockPos.ZERO),
                    "the building is the ship's own");
                helper.assertTrue(Buildings.launch(colony, record).failed().isEmpty(), "the ship is launched");
                helper.assertFalse(presence.moored(ship[0]), "a launched ship is no longer moored");
            })
            .thenIdle(40)
            .thenExecute(() -> {
                var space = WorldSpaces.frame(level, ship[0]).orElseThrow(() -> new AssertionError("the ship stands"));
                helper.assertTrue(space.toWorld(Vec3.ZERO).y < corner.getY() - 0.5,
                    "the launched ship falls freely: " + space.toWorld(Vec3.ZERO));
            }).thenSucceed();
    }

    private static void forceAround(GameTestHelper helper, BlockPos centre, int reach) {
        ServerLevel level = helper.getLevel();
        for (int x = (centre.getX() - reach) >> 4; x <= (centre.getX() + reach) >> 4; x++) {
            for (int z = (centre.getZ() - reach) >> 4; z <= (centre.getZ() + reach) >> 4; z++) {
                int cx = x;
                int cz = z;
                if (level.setChunkForced(cx, cz, true)) {
                    Cleanup.on(helper, () -> level.setChunkForced(cx, cz, false));
                }
            }
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 300)
    public static void onBuiltRegistersBlocksInTheShipsOwnCells(GameTestHelper helper) {
        Deck deck = deck(helper, new BlockPos(168, 100, 40), 3);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        BlockPos anchor = deck.deck();
        BlockPos stored = deck.stored(anchor);
        String source = """
            def draw(site):
                return [blocks("bed", {point(0, 0, 0): "minecraft:red_bed[facing=east,part=foot]",
                                       point(1, 0, 0): "minecraft:red_bed[facing=east,part=head]"},
                               labels = ["bed"])]

            def on_built(b):
                beds = [cell for cell in b.find(label = "bed", block = "minecraft:red_bed")
                        if b.delegation(cell) != None]
                if len(beds) != 1:
                    fail("expected one bed anchor among " + str(b.find(label = "bed", block = "minecraft:red_bed")))
                set(b.block_path(beds[0]), {"as": "bed"})
            """;
        Pattern pattern = Pattern.inline(PATTERN, source);
        Chosen settings = Chosen.load(pattern.knobs(), new CompoundTag());
        var raised = Rounds.drawOnce(level, pattern, new Hint.Zone(stored, stored.east()), settings, Direction.NORTH)
            .thenCompose(once -> {
                var drafted = (Rounds.Once.Drafted) once;
                CompoundTag saved = settings.save();
                saved.putString(BuildingScripts.INLINE_SOURCE, source);
                return BuildPackets.raised(level, presence(colony), drafted.blueprint(), drafted.corner(),
                    "pattern:" + PATTERN, saved, Direction.NORTH, drafted.marks(), Optional.empty());
            });
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, raised::isDone, "bed raised"))
            .thenExecute(() -> {
                helper.assertTrue(raised.join().filed(), "raised: " + raised.join().message());
                var record = Buildings.all(colony).getFirst();
                helper.assertTrue(record.problems().isEmpty(), "on_built ran cleanly: " + record.problems());
                helper.assertValueEqual(record.ledger().size(), 1, "one block registered: " + record.ledger());
                String path = record.ledger().getFirst().path();
                helper.assertTrue(path.startsWith(path(deck)), "the path names the ship: " + path);
                var context = new StateContext(colony, new Actor.Building(record.id()), Scope.COLONY);
                helper.assertValueEqual(StateRegistry.STATES.snapshot(context, false).get(path).toString(),
                    "{\"as\":\"bed\"}", "the snapshot reads the ship's registered bed");
                helper.assertTrue(colony.claims().stream().anyMatch(claim -> claim.what().singleCell()
                    .filter(at -> at.realm().equals(deck.realm())).isPresent()), "the bed is held in the ship's realm");
                helper.assertTrue(Buildings.undo(colony, record).failed().isEmpty(), "undo restores");
                helper.assertTrue(StateRegistry.STATES.snapshot(context, false).get(path).isJsonNull(),
                    "the bed is released");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 300)
    public static void onBuiltLinksATypewriterToTwoTerminals(GameTestHelper helper) {
        Deck deck = deck(helper, new BlockPos(200, 100, 40), 3);
        ServerLevel level = deck.level();
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        BlockPos anchor = deck.deck();
        BlockPos stored = deck.stored(anchor);
        List<BlockPos> receivers = List.of(stored.east(), stored.east().south());
        var receiver = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:redstone_link")).defaultBlockState()
            .setValue(RedstoneLinkBlock.FACING, Direction.UP).setValue(RedstoneLinkBlock.RECEIVER, true);
        for (BlockPos cell : receivers) {
            level.setBlockAndUpdate(cell, receiver);
            // Create builds a receiver's link behaviour on its first read.
            ((RedstoneLinkBlockEntity) level.getBlockEntity(cell)).readClient(new CompoundTag(), level.registryAccess());
        }
        String source = """
            def draw(site):
                return [blocks("helm", {point(0, 0, 0): "folkways_core:anonymous_typewriter[facing=north]"},
                               labels = ["typewriter"])]

            def on_built(b):
                hub = b.find(label = "typewriter")[0]
                set(b.block_path(hub) + "/links", [b.local(1, 0, 0), b.local(1, 0, 1)])
            """;
        Pattern pattern = Pattern.inline(PATTERN, source);
        Chosen settings = Chosen.load(pattern.knobs(), new CompoundTag());
        CompletableFuture<Commissioning.Result>[] raised = new CompletableFuture[1];
        helper.startSequence()
            .thenWaitUntil(() -> receivers.forEach(cell -> helper.assertTrue(BlockLinks.linker().orElseThrow()
                .refusal(level, cell.west(), cell).filter(reason -> !reason.equals("not_a_typewriter")).isEmpty(),
                "waiting for Create to ready the receiver at " + cell)))
            .thenExecute(() -> raised[0] = Rounds.drawOnce(level, pattern, new Hint.Zone(stored, stored), settings,
                Direction.NORTH).thenCompose(once -> {
                    var drafted = (Rounds.Once.Drafted) once;
                    CompoundTag saved = settings.save();
                    saved.putString(BuildingScripts.INLINE_SOURCE, source);
                    return BuildPackets.raised(level, presence(colony), drafted.blueprint(), drafted.corner(),
                        "pattern:" + PATTERN, saved, Direction.NORTH, drafted.marks(), Optional.empty());
                }))
            .thenWaitUntil(AsyncWait.until(helper, () -> raised[0].isDone(), "typewriter raised"))
            .thenExecute(() -> {
                helper.assertTrue(raised[0].join().filed(), "raised: " + raised[0].join().message());
                var record = Buildings.all(colony).getFirst();
                helper.assertTrue(record.problems().isEmpty(), "on_built ran cleanly: " + record.problems());
                helper.assertValueEqual(record.ledger().size(), 1, "one link write: " + record.ledger());
                String path = record.ledger().getFirst().path();
                helper.assertValueEqual(path, path(deck) + anchor.getX() + "," + anchor.getY() + "," + anchor.getZ()
                    + "/links", "the links path names the typewriter in the ship");
                Typewriter writer = (Typewriter) level.getBlockEntity(stored);
                helper.assertValueEqual(Set.copyOf(writer.points()), Set.copyOf(receivers), "both terminals bound");
                receivers.forEach(cell -> helper.assertTrue(level.getBlockEntity(cell) instanceof Terminal,
                    "the receiver became a terminal at " + cell));
                var context = new StateContext(colony, new Actor.Building(record.id()), Scope.COLONY);
                helper.assertValueEqual(StateRegistry.STATES.snapshot(context, false).get(path).getAsJsonArray().size(),
                    2, "the snapshot lists both links");
                var undone = Buildings.undo(colony, record);
                helper.assertTrue(undone.failed().isEmpty() && undone.skipped().isEmpty(), "undo unlinks: " + undone
                    + " ledger " + record.ledger() + " now " + StateRegistry.STATES.snapshot(context, false).get(path));
                helper.assertTrue(writer.points().isEmpty(), "the typewriter lets both go");
                receivers.forEach(cell -> helper.assertTrue(level.getBlockState(cell).getBlock()
                    instanceof RedstoneLinkBlock, "the terminal is a receiver again at " + cell));
            })
            .thenWaitUntil(() -> receivers.forEach(cell -> helper.assertTrue(BlockLinks.linker().orElseThrow()
                .refusal(level, stored, cell).isEmpty(), "the receiver is free again at " + cell)))
            .thenExecute(() -> {
                var record = Buildings.all(colony).getFirst();
                helper.assertTrue(Buildings.rerun(colony, record).failed().isEmpty(), "rerun replays the links");
                helper.assertValueEqual(((Typewriter) level.getBlockEntity(stored)).points().size(), 2,
                    "the replay binds both terminals again");
            }).thenSucceed();
    }

    private static String path(Deck deck) {
        return "blocks/" + StateRegistry.segment(deck.realm().key()) + "/";
    }

    private static BlueprintBuildOrder order(Colony colony, ServerLevel level) {
        return BlueprintBook.load(Reader.of(colony.kept(BuildContent.ID).getCompound("book")), level.registryAccess())
            .allBuildOrders().getFirst();
    }
}
