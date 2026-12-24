package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import io.github.izakyl.folkways.core.command.combat.group.Deployment;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroups;
import io.github.izakyl.folkways.core.command.combat.net.SelectionOrders;
import io.github.izakyl.folkways.core.command.combat.net.UnitOrders;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysItems;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.testing.TestFrame;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class SquadDropTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SquadDropTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 80)
    public static void squadReplacesOldHoldWithLandingDeployment(GameTestHelper helper) {
        var colony = colony(helper);
        var player = keeper(helper, colony);
        var rider = resident(helper, colony, 2);
        var groups = UnitGroups.of(colony);
        var squad = groups.stopSelection(List.of(rider));
        var slot = WorldPos.of(helper.getLevel(), rider.blockPosition());
        squad.hold(new Deployment(slot, slot, new Vec3(0, 0, 1), new Deployment.Formation(2)));
        var orders = ResidentCommands.of(colony);
        var hold = orders.current(rider.id()).orElseThrow();
        var ownership = CombatSelectionOwnership.of(colony);
        ownership.select(player, List.of(rider.id()));
        ownership.trackGroup(player, squad);
        var launcher = board(helper, colony, rider, 2);
        var pod = launcher.pod().orElseThrow();
        ownership.select(player, List.of(pod.getUUID()));
        helper.assertTrue(groups.ofResident(rider.id()).orElseThrow() == squad, "boarding retains the squad");
        helper.runAtTickTime(4, () -> {
            helper.assertTrue(pod.liftOffset(.75f) == 0, "the rider stays on the cabin floor inside the tube");
            launcher.fire();
            helper.assertTrue(pod.liftOffset(.75f) == 0, "the lift stays still in flight");
            helper.assertTrue(!pod.docked() && rider.getVehicle() == pod, "rider in flight");
            helper.assertTrue(groups.ofResident(rider.id()).orElseThrow() == squad, "squad in flight");
            helper.assertTrue(squad.vehicles().contains(pod.getUUID()) && orders.current(rider.id()).isEmpty(),
                "launch registers the pod and ends the old hold");
        });
        helper.runAtTickTime(40, () -> {
            helper.assertTrue(pod.landed() && rider.isAlive() && !rider.isPassenger(), "rider disembarked");
            helper.assertTrue(groups.ofResident(rider.id()).orElseThrow() == squad, "same squad on the ground");
            var landing = orders.current(rider.id()).orElseThrow();
            helper.assertTrue(squad.vehicles().isEmpty() && landing != hold
                && landing.destination().cell().closerThan(rider.blockPosition(), 4),
                "the squad takes a fresh position by the landing site");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 80)
    public static void eachRiderHoldsAsSoonAsTheirPodOpens(GameTestHelper helper) {
        var colony = colony(helper);
        var player = keeper(helper, colony);
        var first = resident(helper, colony, 1);
        var second = resident(helper, colony, 3);
        var groups = UnitGroups.of(colony);
        var squad = groups.stopSelection(List.of(first, second));
        var left = board(helper, colony, first, 1);
        var right = board(helper, colony, second, 3);
        var orders = ResidentCommands.of(colony);
        helper.runAtTickTime(4, left::fire);
        helper.runAtTickTime(16, right::fire);
        ResidentCommands.Order[] firstHold = new ResidentCommands.Order[1];
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(!first.isPassenger() && second.isPassenger() && squad.vehicles().size() == 1,
                "the first rider is out while the second is still in its pod");
        }).thenExecute(() -> {
            helper.assertTrue(orders.current(first.id()).orElseThrow().destination().cell().equals(first.blockPosition()),
                "the first rider holds in place");
            helper.assertTrue(UnitOrders.snapshot(player, colony).units().stream().anyMatch(unit -> unit.id().equals(squad.id())),
                "the squad card is visible after the first landing");
            var selected = List.of(first.id());
            CombatSelectionOwnership.of(colony).select(player, selected);
            helper.assertTrue(SelectionOrders.stop(player, colony.id(), selected), "the first rider accepts orders");
            helper.assertTrue(groups.ofResident(first.id()).orElseThrow() == squad, "the squad stays together");
            firstHold[0] = orders.current(first.id()).orElseThrow();
            helper.assertTrue(orders.current(second.id()).isEmpty(), "the second rider has no ground order yet");
        }).thenWaitUntil(() -> {
            helper.assertTrue(!second.isPassenger() && squad.vehicles().isEmpty(), "both riders are out");
        }).thenExecute(() -> {
            helper.assertTrue(orders.current(first.id()).orElseThrow() == firstHold[0], "the first order is unchanged");
            helper.assertTrue(orders.current(second.id()).orElseThrow().destination().cell().equals(second.blockPosition()),
                "the second rider holds at their own landing site");
        }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aLaunchSignalOnlyFiresTheAddressedTube(GameTestHelper helper) {
        var colony = colony(helper);
        var player = keeper(helper, colony);
        var first = resident(helper, colony, 1);
        var second = resident(helper, colony, 2);
        var other = resident(helper, colony, 3);
        var groups = UnitGroups.of(colony);
        var squad = groups.stopSelection(List.of(first, second));
        groups.stopSelection(List.of(other));
        var left = board(helper, colony, first, 1);
        var right = board(helper, colony, second, 2);
        var unrelated = board(helper, colony, other, 3);
        var ownership = CombatSelectionOwnership.of(colony);
        ownership.select(player, List.of(first.id(), second.id()));
        helper.assertTrue(ownership.selected(player, first) && ownership.selected(player, second),
            "the seated squad can be selected");
        helper.assertTrue(UnitOrders.snapshot(player, colony).units().stream()
            .noneMatch(unit -> unit.id().equals(squad.id())),
            "boarding every member does not expose a squad command card");
        var level = helper.getLevel();
        var fire = Controls.signal(level, WorldSpaces.at(level, left.getBlockPos()), "fire").orElseThrow();
        var operator = resident(helper, colony, 4);
        helper.assertTrue(fire.write(level, operator, Value.PULSE) == Signal.Write.WRITTEN, "the operator fires the tube");
        helper.assertTrue(!left.loaded() && right.loaded() && unrelated.loaded(), "squad membership does not link triggers");
        helper.assertTrue(groups.ofResident(first.id()).orElseThrow() == squad
            && groups.ofResident(second.id()).orElseThrow() == squad,
            "the rider in flight and the seated rider remain in the same squad");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void aFacilityPostSeatsAResidentInACrewPod(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = colony(helper);
        var rider = resident(helper, colony, 3);
        rider.setNoAi(false);
        var at = helper.absolutePos(new BlockPos(1, 2, 1));
        var stack = DropPodContent.stack(PodBlock.Kind.CREW, "");
        var block = (PodBlock) ((BlockItem) stack.getItem()).getBlock();
        level.setBlockAndUpdate(at, block.defaultBlockState());
        block.setPlacedBy(level, at, block.defaultBlockState(), null, stack);
        var pod = level.getEntitiesOfClass(DropPodEntity.class, new AABB(at).inflate(2)).getFirst();
        Cleanup.on(helper, pod::discard);
        var labor = new LaborFixture(colony, level);
        Cleanup.on(helper, labor::close);
        helper.onEachTick(labor::tick);
        var services = DefinedFacilities.of(colony).orElseThrow();
        var xyz = List.of(at.getX(), at.getY(), at.getZ());
        var extent = Map.of("elements", List.of(Map.of("space", Map.of("dimension",
            level.dimension().location().toString()), "min", xyz, "max", xyz),
            Map.of("entity", pod.getUUID().toString())));
        var preview = services.preview("Drop bay", Optional.of(Map.of("name", "Drop bay",
            "extent", extent, "anchor", xyz,
            "posts", Map.of("trooper", Map.of("stance", Map.of("seat_entity", pod.getUUID().toString()))))));
        helper.assertTrue(services.apply(preview).isEmpty(), "a crew pod is a seat: " + preview.problems());
        helper.succeedWhen(() -> helper.assertTrue(rider.getVehicle() == pod,
            "waiting for the resident to take the seat in the pod: " + rider.position()));
    }

    private static Colony colony(GameTestHelper helper) {
        var colony = Colonies.mint(helper.getLevel().getServer());
        Cleanup.on(helper, colony::raze);
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 4; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        }
        return colony;
    }

    private static ServerPlayer keeper(GameTestHelper helper, Colony colony) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "squad_keeper"));
        player.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
        player.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.of(colony.id()));
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(FolkwaysItems.COLONY_BOOK.get()));
        Charters.keep(colony, Charter.founded("Pod squad", player.getUUID()));
        return player;
    }

    private static ResidentEntity resident(GameTestHelper helper, Colony colony, int x) {
        var level = helper.getLevel();
        var rider = PersonBody.RESIDENT.get().create(level);
        rider.setNoAi(true);
        rider.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(x, 2, 2))));
        helper.assertTrue(level.addFreshEntity(rider), "resident spawned");
        Cleanup.on(helper, rider::discard);
        colony.hold(PersonContent.ID, Claimed.Entity.of(rider)).orElseThrow();
        rider.joinColony(colony.id());
        colony.entered(rider);
        return rider;
    }

    private static LauncherBlockEntity board(GameTestHelper helper, Colony colony, ResidentEntity rider, int x) {
        var level = helper.getLevel();
        var at = helper.absolutePos(new BlockPos(x, 5, 1));
        var frame = TestFrame.stored(level, at);
        frame.moveBy(new Vec3(0, 6, 1));
        Cleanup.on(helper, frame.install(true));
        var gate = DropPodContent.LAUNCHER.get().defaultBlockState();
        level.setBlockAndUpdate(at, gate);
        level.setBlockAndUpdate(at.above(), gate.setValue(DropPodLauncher.HALF, DoubleBlockHalf.UPPER));
        var pod = DropPodEntity.createDocked(level, at, PodBlock.Kind.CREW, "");
        Cleanup.on(helper, pod::discard);
        var data = new CompoundTag();
        data.putUUID("seat", pod.getUUID());
        var block = ((BlockItem) DropPodContent.stack(PodBlock.Kind.CREW, "").getItem()).getBlock();
        var lower = (LauncherBlockEntity) level.getBlockEntity(at);
        var upper = (LauncherBlockEntity) level.getBlockEntity(at.above());
        lower.load(new StructureBlockInfo(at, block.defaultBlockState(), data));
        upper.load(new StructureBlockInfo(at.above(),
            block.defaultBlockState().setValue(DropPodLauncher.HALF, DoubleBlockHalf.UPPER), null));
        rider.setPos(pod.position());
        var boarded = Vehicles.of(pod).orElseThrow().boardAvailable(pod, colony, List.of(rider));
        helper.assertTrue(boarded.accepted() && lower.loaded(), "resident aboard a loaded pod");
        return lower;
    }
}
