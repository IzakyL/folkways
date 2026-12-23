package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.shell.create.control.AirshipGameTests;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroup;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroups;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.vanilla.droppod.DropPodContent;
import io.github.izakyl.folkways.vanilla.droppod.DropPodEntity;
import io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity;
import io.github.izakyl.folkways.vanilla.droppod.PodBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import io.github.izakyl.folkways.vanilla.droppod.DropPodLauncher;
import io.github.izakyl.folkways.vanilla.droppod.PodBlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class DropPodGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DropPodGameTests.class);
    }

    private static DropPodEntity place(GameTestHelper helper, BlockPos lower) {
        var level = helper.getLevel();
        var stack = DropPodContent.stack(PodBlock.Kind.CREW, "");
        var block = (PodBlock) ((BlockItem) stack.getItem()).getBlock();
        level.setBlockAndUpdate(lower, block.defaultBlockState());
        block.setPlacedBy(level, lower, block.defaultBlockState(), null, stack);
        var pod = DropPodEntity.at(level, lower).orElseThrow();
        Cleanup.on(helper, pod::discard);
        return pod;
    }

    private static BlockState create(String name) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", name)).defaultBlockState();
    }

    private static LauncherBlockEntity tube(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        var state = DropPodContent.LAUNCHER.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        level.setBlockAndUpdate(pos.above(), state.setValue(DropPodLauncher.HALF,
            net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        return (LauncherBlockEntity) level.getBlockEntity(pos);
    }

    private static DropPodEntity load(GameTestHelper helper, BlockPos pos) {
        var level = helper.getLevel();
        var pod = place(helper, pos.above(2));
        for (int i = 0; i < 2; i++) {
            BlockPos source = pos.above(2 + i);
            var data = (PodBlockEntity) level.getBlockEntity(source);
            var slot = (LauncherBlockEntity) level.getBlockEntity(pos.above(i));
            helper.assertTrue(slot.load(new StructureBlockInfo(source, level.getBlockState(source),
                data.saveWithoutMetadata(level.registryAccess()))), "slot accepts pod half");
            level.setBlockAndUpdate(source, Blocks.AIR.defaultBlockState());
        }
        return pod;
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 700)
    public static void emptyAndBlockedGatesStillFire(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 4, 2));
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        var gate = tube(level, pos);
        gate.fire();
        helper.assertTrue(!gate.loaded(), "empty gate remains unloaded");
        var pod = load(helper, pos);
        helper.assertTrue(gate.loaded() && gate.blocked(), "loaded even if obstructed");
        var estimate = gate.landing();
        gate.fire();
        helper.assertTrue(!gate.loaded(), "chamber cleared");
        helper.runAtTickTime(10, () -> {
            helper.assertTrue(pod.landed(), "blocked pod lands");
            helper.assertTrue(pod.position().distanceTo(estimate) < 1.5, "estimate and landing agree");
        });
        helper.runAtTickTime(620, () -> {
            helper.assertTrue(pod.isRemoved(), "empty landed pod disappears");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 60)
    public static void redstoneOnlyFiresOnRisingEdge(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 4, 2));
        var gate = tube(level, pos);
        var first = load(helper, pos);
        level.setBlockAndUpdate(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(!first.docked() && !gate.loaded(), "first pulse fired");
            load(helper, pos);
        });
        helper.runAtTickTime(12, () -> {
            helper.assertTrue(gate.loaded(), "a held signal did not fire again");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void supplyPodLandsAndSpillsWithoutRecovery(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(2, 4, 2));
        fireSupplyPod(helper, pos);
        var level = helper.getLevel();
        Vec3 expected = Vec3.atBottomCenterOf(pos);
        AABB region = new AABB(pos).inflate(5);
        helper.runAtTickTime(40, () -> {
            var pods = level.getEntitiesOfClass(DropPodEntity.class, region);
            helper.assertTrue(pods.size() == 1, "one landed supply pod");
            var pod = pods.getFirst();
            Cleanup.on(helper, pod::discard);
            helper.assertTrue(pod.landed() && pod.kind() == PodBlock.Kind.SUPPLY && pod.isPickable(),
                "landed supply pod is interactive");
            helper.assertTrue(pod.position().subtract(expected).horizontalDistance() <= .25
                && Math.abs(pod.getY() - expected.y) <= .25, "pod landed directly beneath the gate on the floor");
            for (BlockPos cell : BlockPos.betweenClosed(pos.offset(-4, -2, -4), pos.offset(4, 4, 4))) {
                helper.assertTrue(!(level.getBlockState(cell).getBlock() instanceof PodBlock), "no landed pod block");
            }
            helper.assertTrue(pod.supplies().countItem(Items.APPLE) == 3
                && pod.supplies().countItem(Items.IRON_INGOT) == 5, "contents retained");
            var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
            helper.assertTrue(pod.hurt(level.damageSources().playerAttack(player), 1), "player can break the supply pod");
            helper.assertTrue(pod.isRemoved(), "broken pod removed");
            assertSuppliesSpilled(helper, region);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 700)
    public static void landedSupplyPodExpiresAndSpills(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(2, 4, 2));
        fireSupplyPod(helper, pos);
        var level = helper.getLevel();
        AABB region = new AABB(pos).inflate(5);
        helper.runAtTickTime(40, () -> helper.assertTrue(level.getEntitiesOfClass(DropPodEntity.class, region).size() == 1,
            "landed supply pod waits before expiring"));
        helper.runAtTickTime(660, () -> {
            var pods = level.getEntitiesOfClass(DropPodEntity.class, region);
            Cleanup.on(helper, () -> pods.forEach(Entity::discard));
            helper.assertTrue(pods.isEmpty(), "landed supply pod expires");
            assertSuppliesSpilled(helper, region);
            helper.succeed();
        });
    }

    private static void fireSupplyPod(GameTestHelper helper, BlockPos pos) {
        var level = helper.getLevel();
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        var gate = tube(level, pos);
        var stack = DropPodContent.stack(PodBlock.Kind.SUPPLY, "");
        stack.set(net.minecraft.core.component.DataComponents.CONTAINER,
            net.minecraft.world.item.component.ItemContainerContents.fromItems(
                List.of(new ItemStack(Items.APPLE, 3), new ItemStack(Items.IRON_INGOT, 5))));
        var block = (PodBlock) ((BlockItem) stack.getItem()).getBlock();
        level.setBlockAndUpdate(pos.above(2), block.defaultBlockState());
        block.setPlacedBy(level, pos.above(2), block.defaultBlockState(), null, stack);
        for (int i = 0; i < 2; i++) {
            BlockPos source = pos.above(2 + i);
            var data = (PodBlockEntity) level.getBlockEntity(source);
            var slot = (LauncherBlockEntity) level.getBlockEntity(pos.above(i));
            helper.assertTrue(slot.load(new StructureBlockInfo(source, level.getBlockState(source),
                data.saveWithoutMetadata(level.registryAccess()))), "slot accepts supply pod half");
            level.setBlockAndUpdate(source, Blocks.AIR.defaultBlockState());
        }
        gate.fire();
    }

    private static void assertSuppliesSpilled(GameTestHelper helper, AABB region) {
        var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, region);
        Cleanup.on(helper, () -> drops.forEach(Entity::discard));
        helper.assertTrue(drops.stream().mapToInt(drop -> drop.getItem().getCount()).sum() == 8
            && drops.stream().filter(drop -> drop.getItem().is(Items.APPLE)).mapToInt(drop -> drop.getItem().getCount()).sum() == 3
            && drops.stream().filter(drop -> drop.getItem().is(Items.IRON_INGOT)).mapToInt(drop -> drop.getItem().getCount()).sum() == 5,
            "only the original supplies spilled, with no supply pod item: " + drops);
    }

    private record LandingRig(AirshipGameTests.Deck deck, LauncherBlockEntity gate,
                              DropPodEntity pod, Signal fire, BlockPos floor) {
        ServerLevel level() {
            return deck.level();
        }

        Vec3 estimate() {
            var axes = ((Value.Vector) fire.readings().get("landing").read(level()).orElseThrow()).values();
            return new Vec3(axes.get(0), axes.get(1), axes.get(2));
        }

        void launch(GameTestHelper helper) {
            var operator = PersonBody.RESIDENT.get().create(level());
            operator.setPos(deck.space().toWorld(deck.deck().east().above().getBottomCenter()));
            helper.assertTrue(fire.write(level(), operator, Value.PULSE) == Signal.Write.WRITTEN, "fire pulse accepted");
            helper.assertTrue(!gate.loaded(), "ship gate cleared");
        }
    }

    private static LandingRig landingRig(GameTestHelper helper, int x) {
        var deck = AirshipGameTests.deck(helper, new BlockPos(x, 100, 192), 3);
        var level = deck.level();
        var floor = new BlockPos(x, 70, 192);
        var previous = new LinkedHashMap<BlockPos, BlockState>();
        for (BlockPos cell : BlockPos.betweenClosed(floor.offset(-12, 0, -12), floor.offset(12, 0, 12))) {
            BlockPos saved = cell.immutable();
            previous.put(saved, level.getBlockState(saved));
            level.setBlockAndUpdate(saved, Blocks.STONE.defaultBlockState());
        }
        Cleanup.on(helper, () -> previous.forEach(level::setBlockAndUpdate));
        BlockPos pos = deck.stored(deck.deck().below());
        var gate = tube(level, pos);
        var pod = load(helper, pos);
        var fire = Controls.signal(level, WorldSpaces.at(level, pos), "fire").orElseThrow(() -> new AssertionError("gate control resolves"));
        return new LandingRig(deck, gate, pod, fire, floor);
    }

    private static Colony colony(GameTestHelper helper) {
        var colony = Colonies.mint(helper.getLevel().getServer());
        Cleanup.on(helper, colony::raze);
        return colony;
    }

    private static ResidentEntity resident(GameTestHelper helper, Colony colony, Vec3 feet) {
        var body = PersonBody.RESIDENT.get().create(helper.getLevel());
        body.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
        body.setNoAi(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(body), "resident spawned");
        Cleanup.on(helper, body::discard);
        helper.assertTrue(colony.hold(PersonContent.ID, Claimed.Entity.of(body)).isPresent(),
            "resident registered with colony");
        body.joinColony(colony.id());
        colony.entered(body);
        body.pack().setItem(0, new ItemStack(Items.COOKED_BEEF, 32));
        body.setPos(feet);
        return body;
    }

    private static void board(GameTestHelper helper, DropPodEntity pod, ResidentEntity rider) {
        rider.setPos(pod.position());
        Colony colony = Colonies.of(helper.getLevel().getServer(), rider.colonyId().orElseThrow()).orElseThrow();
        var result = Vehicles.of(pod).orElseThrow().boardAvailable(pod, colony, List.of(rider));
        helper.assertTrue(result.accepted(), "resident boarded: " + result.key()
            + ", resident=" + rider.position() + ", pod=" + pod.position()
            + ", vehicle=" + rider.getVehicle() + ", owner=" + pod.owner());
    }

    private static double horizontal(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    private static void assertLanding(GameTestHelper helper, LandingRig rig, DropPodEntity pod, Vec3 estimate) {
        helper.assertTrue(pod.landed(), "pod landed");
        helper.assertTrue(Math.abs(pod.getY() - rig.floor().getY() - 1) < .2, "pod landed on ground: " + pod.position());
        helper.assertTrue(horizontal(pod.position(), estimate) <= 1.5,
            "actual landing " + pod.position() + " matches estimate " + estimate);
    }

    private static void assertInCabin(GameTestHelper helper, DropPodEntity pod, ResidentEntity rider) {
        helper.assertTrue(rider.getVehicle() == pod && !pod.shouldRiderSit(), "resident rides upright");
        // Sample the attachment even if this ship has not yet ticked its passenger.
        pod.positionRider(rider);
        Vec3 floor = pod.position().add(0, -2.0 / 16, 0);
        helper.assertTrue(rider.position().distanceTo(floor) < .001,
            "feet rest on the cabin floor: " + rider.position() + " vs " + floor);
    }

    private static void assertStanding(GameTestHelper helper, DropPodEntity pod, ResidentEntity rider) {
        var level = helper.getLevel();
        BlockPos feet = rider.blockPosition();
        helper.assertTrue(rider.isAlive() && rider.getVehicle() == null, "resident disembarked alive");
        helper.assertTrue(horizontal(pod.position(), rider.position()) >= .5
            && horizontal(pod.position(), rider.position()) <= 4, "resident stands beside the pod");
        helper.assertTrue(level.isEmptyBlock(feet) && level.isEmptyBlock(feet.above())
            && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP),
            "resident stands in a clear cell with solid footing: " + feet);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void aPodOnAShipFiresThroughTheGate(GameTestHelper helper) {
        var rig = landingRig(helper, 84);
        var colony = colony(helper);
        var rider = resident(helper, colony, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
        var groups = UnitGroups.of(colony);
        var squad = groups.stopSelection(List.of(rider));
        board(helper, rig.pod(), rider);
        float health = rider.getHealth();
        helper.onEachTick(() -> helper.assertTrue(rider.getHealth() == health, "resident took no damage"));
        helper.runAtTickTime(20, () -> {
            helper.assertTrue(rig.pod().docked() && rig.pod().getFirstPassenger() == rider, "passenger stays in loaded pod");
            assertInCabin(helper, rig.pod(), rider);
            Vec3 estimate = rig.estimate();
            helper.assertTrue(horizontal(estimate, rig.pod().position()) < 1.5
                && Math.abs(estimate.y - rig.floor().getY() - 1) < .2, "level ship predicts ground directly below");
            rig.launch(helper);
            helper.startSequence().thenWaitUntil(() -> assertLanding(helper, rig, rig.pod(), estimate))
                .thenExecuteAfter(5, () -> {
                    assertInCabin(helper, rig.pod(), rider);
                    helper.assertTrue(rig.pod().liftOffset(0) < -1.5, "platform buried while the roof opens");
                }).thenExecuteAfter(6, () -> {
                    float offset = rig.pod().liftOffset(0);
                    helper.assertTrue(offset > -1.5 && offset < 0, "platform raises the resident");
                }).thenExecuteAfter(7, () -> {
                    helper.assertTrue(rig.pod().cabinFloor(0) == 1 / 16f, "the one-pixel platform rests on the ground");
                    assertStanding(helper, rig.pod(), rider);
                    helper.assertTrue(groups.ofResident(rider.getUUID()).orElseThrow() == squad, "original squad retained");
                }).thenSucceed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 120)
    public static void eachSquadMemberHoldsAtTheirOwnLanding(GameTestHelper helper) {
        var rig = landingRig(helper, 244);
        var secondGate = rig.deck().stored(rig.deck().deck().east(2).below());
        var gate = tube(rig.level(), secondGate);
        var second = load(helper, secondGate);
        var colony = colony(helper);
        var firstRider = resident(helper, colony, rig.pod().position());
        var secondRider = resident(helper, colony, second.position());
        board(helper, rig.pod(), firstRider);
        board(helper, second, secondRider);
        var groups = UnitGroups.of(colony);
        // Wait for the forced chunks around the remote deck to start tracking both passengers.
        helper.runAtTickTime(10, () -> {
            var squad = groups.form(List.of(firstRider, secondRider));
            var id = squad.id();
            rig.launch(helper);
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(rig.pod().landed(), "first impact"))
                .thenExecute(() -> {
                    gate.fire();
                    helper.assertTrue(squad.vehicles().equals(Set.of(rig.pod().getUUID(), second.getUUID())),
                        "both pods carry the same squad");
                }).thenWaitUntil(() -> assertStanding(helper, rig.pod(), firstRider))
                .thenExecute(() -> {
                    helper.assertTrue(squad.vehicles().equals(Set.of(second.getUUID())), "only the second rider is still aboard");
                    helper.assertTrue(squad.destinations().keySet().equals(Set.of(firstRider.getUUID()))
                        && squad.destinations().get(firstRider.getUUID()).equals(WorldSpaces.at(firstRider)),
                        "the first rider holds immediately where they landed");
                }).thenWaitUntil(() -> assertStanding(helper, second, secondRider))
                .thenExecute(() -> {
                    for (var rider : List.of(firstRider, secondRider)) {
                        helper.assertTrue(groups.ofResident(rider.getUUID()).orElseThrow().id().equals(id),
                            "same squad after landing");
                    }
                    helper.assertTrue(squad.vehicles().isEmpty(), "both seats released");
                    helper.assertTrue(squad.phase() == UnitGroup.Phase.LINE || squad.phase() == UnitGroup.Phase.HOLDING,
                        "each rider holds after landing: " + squad.phase());
                    helper.assertTrue(squad.destinations().size() == 2 && squad.destinations().values().stream()
                        .allMatch(at -> at.cell().closerThan(rig.floor(), 9)), "both slots near landing site");
                }).thenSucceed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void impactHurtsEnemiesButNotResidentsOrBlocks(GameTestHelper helper) {
        var rig = landingRig(helper, 116);
        var colony = colony(helper);
        var rider = resident(helper, colony, rig.pod().position());
        board(helper, rig.pod(), rider);
        Vec3 estimate = rig.estimate();
        var friendly = resident(helper, colony, estimate.add(-2, 0, 0));
        var enemy = EntityType.ZOMBIE.create(rig.level());
        // Keep AI physics enabled so the zombie can actually travel when knocked back.
        enemy.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
        enemy.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(0);
        enemy.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
        enemy.setPos(estimate.add(2, 0, 0));
        rig.level().addFreshEntity(enemy);
        Cleanup.on(helper, enemy::discard);
        float friendlyHealth = friendly.getHealth();
        float enemyHealth = enemy.getHealth();
        Vec3 enemyStart = enemy.position();
        var fragile = new LinkedHashMap<BlockPos, BlockState>();
        BlockPos centre = BlockPos.containing(estimate);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            fragile.put(centre.relative(direction, 2).relative(direction.getClockWise(), 2), Blocks.GLASS.defaultBlockState());
            BlockPos flower = centre.relative(direction, 2).relative(direction.getClockWise());
            rig.level().setBlockAndUpdate(flower.below(), Blocks.DIRT.defaultBlockState());
            fragile.put(flower, Blocks.POPPY.defaultBlockState());
        }
        fragile.forEach(rig.level()::setBlockAndUpdate);
        Cleanup.on(helper, () -> fragile.keySet().forEach(cell -> rig.level().removeBlock(cell, false)));
        rig.launch(helper);
        helper.startSequence().thenWaitUntil(() -> assertLanding(helper, rig, rig.pod(), estimate))
            .thenExecuteAfter(4, () -> {
                helper.assertTrue(enemy.getHealth() < enemyHealth, "enemy damaged by impact");
                helper.assertTrue(horizontal(enemy.position(), enemyStart) > .25
                    && horizontal(enemy.position(), rig.pod().position()) > horizontal(enemyStart, rig.pod().position()),
                    "enemy knocked away from impact: " + enemyStart + " -> " + enemy.position());
                helper.assertTrue(friendly.getHealth() == friendlyHealth, "colony resident unharmed");
                fragile.forEach((cell, state) -> helper.assertTrue(rig.level().getBlockState(cell).equals(state),
                    "fragile block intact at " + cell));
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void tiltedShipPredictsAnOffsetLanding(GameTestHelper helper) {
        var rig = landingRig(helper, 148);
        var pose = rig.deck().ship().logicalPose();
        pose.orientation().rotateZ(Math.toRadians(20));
        Vec3 underneath = rig.deck().space().toWorld(Vec3.atBottomCenterOf(rig.deck().deck().below()));
        Vec3 estimate = rig.estimate();
        helper.assertTrue(horizontal(estimate, underneath) > 3, "tilt shifts the predicted landing more than three blocks");
        rig.launch(helper);
        helper.succeedWhen(() -> assertLanding(helper, rig, rig.pod(), estimate));
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 700)
    public static void landedCrewPodExpiresWithoutDrops(GameTestHelper helper) {
        var rig = landingRig(helper, 180);
        helper.runAtTickTime(10, () -> {
            var rider = resident(helper, colony(helper), rig.pod().position());
            board(helper, rig.pod(), rider);
            Vec3 estimate = rig.estimate();
            rig.launch(helper);
            helper.startSequence().thenWaitUntil(() -> assertLanding(helper, rig, rig.pod(), estimate))
                .thenExecuteAfter(18, () -> assertStanding(helper, rig.pod(), rider))
                .thenExecuteAfter(557, () -> helper.assertTrue(!rig.pod().isRemoved(), "pod remains temporarily after landing"))
                .thenExecuteAfter(30, () -> {
                    helper.assertTrue(rig.pod().isRemoved(), "pod expires about 600 ticks after landing");
                    helper.assertTrue(rig.level().getEntitiesOfClass(ItemEntity.class,
                        new AABB(estimate, estimate).inflate(6)).isEmpty(), "no items dropped by self-destruction");
                }).thenSucceed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 120)
    public static void flightSurvivesEntitySaveAndReload(GameTestHelper helper) {
        var rig = landingRig(helper, 212);
        helper.runAtTickTime(10, () -> {
            var colony = colony(helper);
            var rider = resident(helper, colony, rig.pod().position());
            board(helper, rig.pod(), rider);
            Vec3 estimate = rig.estimate();
            rig.launch(helper);
            double startY = rig.pod().getY();
            int started = rig.pod().tickCount;
            // A newly loaded chunk may start ticking entities after the test clock advances.
            helper.startSequence().thenWaitUntil(() ->
                helper.assertTrue(rig.pod().tickCount - started >= 3, "pod has advanced in flight")
            ).thenExecute(() -> {
                int elapsed = rig.pod().tickCount - started;
                double distance = startY - rig.pod().getY();
                helper.assertTrue(elapsed > 0 && Math.abs(distance - elapsed * 3) < .01,
                    "level crew pod drops three blocks per tick, matching Liberate: " + distance + " in " + elapsed);
                helper.assertTrue(!rig.pod().docked() && !rig.pod().landed(), "saved in flight");
                assertInCabin(helper, rig.pod(), rider);
                var position = rig.pod().position();
                var velocity = rig.pod().getDeltaMovement();
                var saved = new CompoundTag();
                helper.assertTrue(rig.pod().save(saved), "pod and its passenger saved");
                rider.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                rig.pod().remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                var restored = (DropPodEntity) EntityType.loadEntityRecursive(saved, rig.level(), entity -> entity);
                helper.assertTrue(restored != null && rig.level().tryAddFreshEntityWithPassengers(restored), "pod tree restored");
                Cleanup.on(helper, restored::discard);
                helper.assertTrue(restored.getFirstPassenger() instanceof ResidentEntity, "resident restored with pod");
                var passenger = (ResidentEntity) restored.getFirstPassenger();
                Cleanup.on(helper, passenger::discard);
                helper.assertTrue(passenger.getUUID().equals(rider.getUUID()), "same resident restored");
                helper.assertTrue(restored.position().distanceTo(position) < .01
                    && restored.getDeltaMovement().distanceTo(velocity) < .01, "position and velocity persisted");
                helper.startSequence().thenWaitUntil(() -> assertLanding(helper, rig, restored, estimate))
                    .thenExecuteAfter(18, () -> {
                        assertStanding(helper, restored, passenger);
                        helper.assertTrue(passenger.colonyId().orElseThrow().equals(colony.id()), "colony retained across reload");
                    }).thenSucceed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void aResidentStaysWithAPistonLoadedPodOnAShip(GameTestHelper helper) {
        var deck = AirshipGameTests.deck(helper, new BlockPos(100, 100, 156), 3);
        var level = deck.level();
        BlockPos pos = deck.stored(deck.deck().below());
        var gate = tube(level, pos);
        var pod = place(helper, pos.above(2));
        var rider = PersonBody.RESIDENT.get().create(level);
        rider.setPos(pod.position());
        level.addFreshEntity(rider);
        Cleanup.on(helper, rider::discard);
        helper.assertTrue(rider.startRiding(pod, true), "resident boards");
        BlockPos piston = pos.above(4);
        level.setBlockAndUpdate(piston, create("mechanical_piston")
            .setValue(BlockStateProperties.FACING, Direction.DOWN)
            .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        for (int i = 1; i <= 2; i++) {
            level.setBlockAndUpdate(piston.above(i), create("piston_extension_pole")
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        }
        // The motor and its actuator must remain physically connected to the Sable hull when the
        // pod and piston poles become a separate moving contraption.
        for (int i = 0; i <= 4; i++) {
            level.setBlockAndUpdate(pos.west(2).above(i), Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(piston.west(), create("creative_motor")
            .setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.succeedWhen(() -> {
            var motor = (com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity) level.getBlockEntity(piston.west());
            var actuator = (com.simibubi.create.content.contraptions.piston.MechanicalPistonBlockEntity) level.getBlockEntity(piston);
            helper.assertTrue(gate.loaded(), "piston loaded the two-cell pod: actuator="
                + (actuator == null ? level.getBlockState(piston) : actuator.getSpeed() + "/" + actuator.offset + "/" + actuator.getLastAssemblyException())
                + ", motor=" + (motor == null ? "missing" : motor.getTheoreticalSpeed()) + ", pod=" + pod.position()
                + ", source=" + level.getBlockState(pos.above(2)) + ", tube=" + level.getBlockState(pos));
            helper.assertTrue(!(level.getBlockState(pos.above(2)).getBlock() instanceof PodBlock)
                && !(level.getBlockState(pos.above(3)).getBlock() instanceof PodBlock), "pod is out of loading cells");
            helper.assertTrue(pod.getFirstPassenger() == rider && gate.pod().orElse(null) == pod,
                "the resident and original seat reached the chamber");
            var before = pod.position();
            var pose = deck.ship().logicalPose();
            pose.position().add(2, 0, 0);
            pod.tick();
            helper.assertTrue(pod.position().distanceTo(before) > 1, "seat followed ship motion");
            assertInCabin(helper, pod, rider);
        });
    }
    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void stickyPistonRetrievesTheSameSeat(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 3, 4));
        var gate = tube(level, pos);
        var pod = place(helper, pos.above(2));
        var rider = EntityType.PIG.create(level);
        rider.setPos(pod.position());
        level.addFreshEntity(rider);
        Cleanup.on(helper, rider::discard);
        helper.assertTrue(rider.startRiding(pod), "rider boards");
        BlockPos piston = pos.above(4);
        level.setBlockAndUpdate(piston, create("sticky_mechanical_piston")
            .setValue(BlockStateProperties.FACING, Direction.DOWN)
            .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        for (int i = 1; i <= 2; i++) {
            level.setBlockAndUpdate(piston.above(i), create("piston_extension_pole")
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        }
        level.setBlockAndUpdate(piston.west(), create("creative_motor").setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.startSequence().thenWaitUntil(() -> {
            Vec3 from = pod.movingCabin(0).orElse(Vec3.ZERO);
            Vec3 to = pod.movingCabin(1).orElse(Vec3.ZERO);
            helper.assertTrue(from.y > to.y, "piston carries the seat down");
            helper.assertTrue(pod.movingCabin(.5F).orElseThrow().distanceTo(from.lerp(to, .5)) < .001,
                "the occupant follows the moving cabin between ticks");
        }).thenWaitUntil(() -> {
            helper.assertTrue(gate.loaded(), "sticky piston loaded pod");
            helper.assertTrue(pod.movingCabin(.5F).isEmpty(), "loaded pod released the piston");
        })
            .thenExecute(() -> ((com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity)
                level.getBlockEntity(piston.west())).generatedSpeed.setValue(-16))
            .thenWaitUntil(() -> {
                helper.assertTrue(!gate.loaded() && PodBlock.lower(level.getBlockState(pos.above(2))), "pod pulled out");
                helper.assertTrue(rider.getVehicle() == pod, "the same rider stays aboard");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 150)
    public static void ropePulleyCannotLoadAPod(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 3, 4));
        var gate = tube(level, pos);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        place(helper, pos.above(2));
        BlockPos pulley = pos.above(4);
        level.setBlockAndUpdate(pulley, create("rope_pulley").setValue(BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.X));
        level.setBlockAndUpdate(pulley.west(), create("creative_motor").setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.runAtTickTime(100, () -> {
            helper.assertTrue(level.getBlockEntity(pos) == gate && gate.contained() == null,
                "the pulley cannot insert a pod into the tube");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void verticalGantryCannotLoadAPod(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 3, 4));
        var gate = tube(level, pos);
        place(helper, pos.above(2));
        BlockPos top = pos.above(3).west(2);
        var start = com.simibubi.create.content.kinetics.gantry.GantryShaftBlock.Part.START;
        var middle = com.simibubi.create.content.kinetics.gantry.GantryShaftBlock.Part.MIDDLE;
        var end = com.simibubi.create.content.kinetics.gantry.GantryShaftBlock.Part.END;
        for (int i = 0; i < 3; i++) {
            level.setBlockAndUpdate(top.below(i), create("gantry_shaft")
                .setValue(BlockStateProperties.FACING, Direction.DOWN)
                .setValue(com.simibubi.create.content.kinetics.gantry.GantryShaftBlock.PART, i == 0 ? start : i == 2 ? end : middle));
        }
        var carriage = create("gantry_carriage").setValue(BlockStateProperties.FACING, Direction.EAST);
        if (com.simibubi.create.content.contraptions.gantry.GantryCarriageBlock.getValidGantryShaftAxis(carriage) != Direction.Axis.Y) {
            carriage = carriage.cycle(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        }
        level.setBlockAndUpdate(top.east(), carriage);
        var glue = new com.simibubi.create.content.contraptions.glue.SuperGlueEntity(level,
            net.minecraft.world.phys.AABB.encapsulatingFullBlocks(top.east(), top.east(2)));
        level.addFreshEntity(glue);
        Cleanup.on(helper, glue::discard);
        level.setBlockAndUpdate(top.above(), create("creative_motor").setValue(BlockStateProperties.FACING, Direction.DOWN));
        helper.runAtTickTime(100, () -> {
            helper.assertTrue(level.getBlockEntity(pos) == gate && gate.contained() == null,
                "the gantry cannot insert a pod into the tube");
            helper.succeed();
        });
    }
}
