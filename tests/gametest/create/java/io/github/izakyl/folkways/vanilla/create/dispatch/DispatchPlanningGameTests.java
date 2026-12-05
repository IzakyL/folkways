package io.github.izakyl.folkways.vanilla.create.dispatch;

import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.packagePort.PackagePortBlockEntity;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyStocks;
import io.github.izakyl.folkways.core.inventory.api.InventoryFeedback;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.inventory.internal.InventoryObservations;
import io.github.izakyl.folkways.core.inventory.internal.Stands;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Produce;
import io.github.izakyl.folkways.core.plan.api.Refinement;
import io.github.izakyl.folkways.core.plan.internal.Crew;
import io.github.izakyl.folkways.core.plan.internal.PlanningFixture;
import io.github.izakyl.folkways.core.plan.internal.PlanningFixture.Owed;
import io.github.izakyl.folkways.core.plan.internal.Situation;
import io.github.izakyl.folkways.core.plan.internal.Stock;
import io.github.izakyl.folkways.core.runtime.ColonyLabor;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetwork;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.testing.Proxies;
import io.github.izakyl.folkways.core.transport.api.TransportPublication;
import io.github.izakyl.folkways.core.transport.api.TransportSnapshot;
import io.github.izakyl.folkways.core.transport.api.TransportTravel;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.internal.Commit;
import io.github.izakyl.folkways.core.world.api.Stand;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class DispatchPlanningGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DispatchPlanningGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unobservedPortApproachTracksObstruction(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockPos feet = at.east();
        level.setBlockAndUpdate(feet.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        var colony = Colonies.mint(level.getServer());
        try {
            var dispatch = colony.service(DispatchContent.ID, DispatchPresence.class).orElseThrow();
            WorldPos port = WorldPos.of(level, at);
            WorldPos standing = WorldPos.of(level, feet);
            helper.assertTrue(dispatch.stancesAt(level, port).orElseThrow().cells().contains(standing),
                "the uncatalogued port has a supported stance");
            level.setBlockAndUpdate(feet, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            helper.assertTrue(dispatch.stancesAt(level, port).stream().noneMatch(s -> s.cells().contains(standing)),
                "a wall immediately removes a cached stance");
            level.removeBlock(feet, false);
            helper.assertTrue(dispatch.stancesAt(level, port).orElseThrow().cells().contains(standing),
                "opening the approach restores the stance");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void keeperPostUpdatesStanceWithoutChangingItsKey(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos seat = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockPos feet = seat.east();
        level.setBlockAndUpdate(feet.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(seat.west().below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        UUID id = UUID.randomUUID();
        PackageNetwork original = PackageNetworks.get();
        PackageNetworks.install(Proxies.of(PackageNetwork.class, (proxy, method, args) -> switch (method.getName()) {
            case "desksOf" -> List.of(seat.west());
            case "seatsBeside" -> args[1].equals(seat.west()) ? List.of(seat) : List.of();
            default -> method.invoke(PackageNetwork.absent(), args);
        }));
        Colony colony = Colonies.mint(level.getServer());
        try {
            WorldPos at = WorldPos.of(level, seat);
            WorldPos standing = WorldPos.of(level, feet);
            colony.hold(DispatchContent.ID, new Claimed.Block(at)).orElseThrow();
            DispatchPresence dispatch = colony.service(DispatchContent.ID, DispatchPresence.class).orElseThrow();
            dispatch.take(id);
            dispatch.refresh(level.getServer());
            var first = dispatch.keeperPosts(level).getFirst();
            helper.assertTrue(first.stance().cells().contains(standing), "the keeper can approach the seat");
            level.setBlockAndUpdate(feet, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            dispatch.refresh(level.getServer());
            var blocked = dispatch.keeperPosts(level).getFirst();
            helper.assertTrue(blocked.key().equals(first.key()) && !blocked.stance().cells().contains(standing),
                "the existing post retains its identity but withdraws the obstruction");
            level.removeBlock(feet, false);
            dispatch.refresh(level.getServer());
            var opened = dispatch.keeperPosts(level).getFirst();
            helper.assertTrue(opened.key().equals(first.key()) && opened.stance().cells().contains(standing),
                "the opened seat is reachable again");
        } finally {
            colony.raze();
            PackageNetworks.install(original);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void nativePortArrivalsRemainInDispatch(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(at, BuiltInRegistries.BLOCK.get(
            ResourceLocation.fromNamespaceAndPath("create", "white_postbox")).defaultBlockState());
        var port = (PackagePortBlockEntity) level.getBlockEntity(at);
        WorldPos cell = WorldPos.of(level, at);
        Colony colony = Colonies.mint(level.getServer());
        colony.hold(DispatchContent.PORT, new Claimed.Block(cell)).orElseThrow();
        DispatchPresence dispatch = colony.service(DispatchContent.ID, DispatchPresence.class).orElseThrow();
        ItemStack parcel = PackageItem.containing(List.of(new ItemStack(Items.BREAD, 5)));
        port.inventory.setStackInSlot(0, parcel.copy());
        dispatch.refresh(level.getServer());
        helper.runAfterDelay(20, () -> {
            try {
                helper.assertTrue(PackageNetworks.get().parcelsAt(level, at).size() == 1,
                    "Dispatch can read the parcel from its postbox");
                helper.assertTrue(dispatch.endpoints(level.dimension()).stream()
                    .noneMatch(endpoint -> endpoint.anchor().equals(cell)),
                    "Dispatch publishes only source shelves to the inventory index");
                helper.assertTrue(!colony.inventory().snapshot().stores().containsKey(Stash.at(cell))
                    && ColonyStocks.available(colony, level.getServer(), Goods.specOf(parcel)) == 0,
                    "pending parcels and their postbox stay outside colony stock");
                helper.succeed();
            } finally {
                colony.raze();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void networkContainersAppearInColonyStockOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos chest = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        Containers.at(level, chest).orElseThrow().setItem(0, new ItemStack(Items.IRON_INGOT, 12));
        UUID id = UUID.randomUUID();
        PackageNetwork original = PackageNetworks.get();
        PackageNetworks.install(Proxies.of(PackageNetwork.class, (proxy, method, args) -> switch (method.getName()) {
            case "containersOf" -> List.of(chest);
            case "summaryOf" -> List.of(new PackageNetwork.Supply(new ItemStack(Items.IRON_INGOT), 12));
            default -> method.invoke(PackageNetwork.absent(), args);
        }));
        Colony colony = Colonies.mint(level.getServer());
        try {
            colony.hold(DispatchContent.ID,
                new Claimed.Block(WorldPos.of(level, chest))).orElseThrow();
            DispatchPresence dispatch = colony.service(DispatchContent.ID, DispatchPresence.class).orElseThrow();
            dispatch.take(id);
            dispatch.refresh(level.getServer());
            ColonyData data = ColonyData.find(level.getServer(), colony.id()).orElseThrow();
            data.inventory().advance(level, data.works(), Map.of());
            ItemSpec iron = ItemSpec.of(Items.IRON_INGOT);
            helper.assertTrue(ColonyStocks.available(colony, level.getServer(), iron) == 12,
                "a network container is counted without being registered as a store");
            colony.stores(DispatchContent.ID, level.dimension(), List.of(WorldPos.of(level, chest)));
            data.inventory().advance(level, data.works(), Map.of());
            ItemSpec concreteIron = Goods.specOf(new ItemStack(Items.IRON_INGOT));
            helper.assertTrue(ColonyStocks.available(colony, level.getServer(), iron) == 12
                    && ColonyStocks.tally(colony, level.getServer()).get(concreteIron) == 12,
                "a container offered both ways is counted once in both stock views");
            dispatch.release(id);
            dispatch.refresh(level.getServer());
            colony.stores(DispatchContent.ID, level.dimension(), List.of());
            data.inventory().advance(level, data.works(), Map.of());
            InventoryObservations.work(data.inventory(), level.getServer(), 1_000);
            helper.assertTrue(ColonyStocks.available(colony, level.getServer(), iron) == 0,
                "a returned network no longer contributes its containers");
            helper.succeed();
        } finally {
            colony.raze();
            PackageNetworks.install(original);
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void aHandPackedOrderIsAdoptedOnlyWhenItsEntireSpecificationIsAccepted(GameTestHelper helper) {
        withFake(helper, fake -> {
            var fixture = new PlanningFixture(helper);
            var nodes = new LinkedHashMap<UUID, CollectNode>();
            var port = fixture.source.at(fixture.source.cell().above());
            var dock = new Depot.Dock(fixture.target, Stances.at(fixture.target),
                new NetworkSnapshot.Port("far", true, List.of(), Optional.empty(), 0), 0, true);
            var desk = new Counter.Desk(fixture.source, Stances.at(fixture.source), port, List.of(dock));
            var counter = new Counter(UUID.randomUUID(), new WorkSite.AtBlock(fixture.source), List.of(desk), nodes,
                new Eta(), (level, from, to, parcel, collect) -> true, 1);
            ItemSpec broad = ItemSpec.of(Items.IRON_INGOT);
            var sent = CollectNode.sentByHand(fixture.target, Stances.at(fixture.target), broad, 6, 1, 20,
                desk.route(), "far", new Eta(), nodes, -42);
            sent.sent(helper.getLevel().getGameTime());
            sent.setAdrift();
            nodes.put(sent.id(), sent);
            fake.arrived.put(-42, 6);
            ItemSpec named =
                broad.withComponents(
                DataComponentMap.builder()
                .set(DataComponents.CUSTOM_NAME, Component.literal("Reserved"))
                .build());
            var wanted =
                Produce.of(
                ResourceLocation.withDefaultNamespace("test"),
                new WorkSite.AtBlock(fixture.target),
                named,
                6,
                Produce.UNBOUNDED);
            // Packing anew is a transport, laid by the planner; the post only offers what is already on its way.
            helper.assertTrue(counter.adrift().options(wanted, Grown.of(wanted)).isEmpty()
                    && nodes.get(sent.id()) == sent && fake.arrived.get(-42) == 6,
                "a constrained need does not inherit an ordinary parcel's order number, which stays untouched");
            var accepted =
                Produce.of(
                ResourceLocation.withDefaultNamespace("test"),
                new WorkSite.AtBlock(fixture.target),
                broad,
                6,
                Produce.UNBOUNDED);
            var adoption = counter.adrift().options(accepted, Grown.of(accepted)).getFirst();
            adoption.holds()
                .forEach(hold -> helper.assertTrue(hold.take().isEmpty(), "the compatible order"
                    + " can be"
                    + " adopted"));
            var adopted = (CollectNode) adoption.replacement().nodes().getFirst();
            helper.assertTrue(adopted.handOrder() == -42 && adopted.readiness(helper.getLevel()).isReady()
                    && Commit.run(helper.getLevel(), adopted, fixture.worker) instanceof Outcome.Done,
                "a compatible adoption still collects the existing physical parcel without sending another");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void acceptedPendingNodeSurvivesReplanningWithoutOrderingAgain(GameTestHelper helper) {
        withFake(helper, (fake, solver) -> {
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
            Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
            UUID network = UUID.randomUUID();
            Depot depot = depot(fixture, nodes, network, List.of(), fake.supply());
            Owed delivery = new Owed(new WorkSite.AtBlock(fixture.target),
                Stances.at(fixture.target), iron, 32);
            List<Grown> goals = delivery.goals();
            Stock stock = shelfStock(fixture, depot.shelves());
            var situation = dispatchSituation(fixture, stock, depot);
            var solved = solver.solve(situation, fixture.crew, goals, List.of(), 0);
            helper.assertTrue(solved.weave().vertices().size() == 2 && nodes.size() == 1,
                "collection and delivery must form one carrying chain without requiring a staging chest");
            CollectNode collect = nodes.values().iterator().next();
            helper.assertTrue(fake.sent.isEmpty(), "speculative planning must not send external orders");
            ColonyLabor labor = new ColonyLabor(new ColonyData(), helper.getLevel().dimension());
            PlanningFixture.apply(labor, helper.getLevel(), solved);
            helper.assertTrue(fake.sent.equals(List.of(32L)) && !collect.readiness(helper.getLevel()).isReady(),
                "accepting the graph orders once and keeps collection pending");
            for (long tick : List.of(20L, 600L, 1200L)) {
                solved = solver.solve(situation, fixture.crew, goals, List.of(), tick);
                PlanningFixture.apply(labor, helper.getLevel(), solved);
                helper.assertTrue(solved.weave().vertices().containsKey(collect.id()) && nodes.size() == 1,
                    "the outstanding producer must remain on the graph");
            }
            var hand = fixture.crew.hands().getFirst();
            var larger = new Crew(List.of(
                new Crew.Hand(hand.who(), hand.at(),
                    12, 128, hand.pace(), hand.licences(), hand.tools(), hand.holding())));
            solved = solver.solve(situation, larger, goals, List.of(), 1220);
            PlanningFixture.apply(labor, helper.getLevel(), solved);
            helper.assertTrue(solved.weave().vertices().containsKey(collect.id()),
                "a capacity change must not recreate a producer which has already ordered goods");
            helper.assertTrue(fake.sent.equals(List.of(32L)), "replanning must not submit another request");
            var full = new Crew(List.of(new Crew.Hand(hand.who(), hand.at(),
                0, 12, hand.pace(), hand.licences(), hand.tools(), Optional.empty())));
            var waiting = solver.solve(situation, full, goals, List.of(), 1221);
            PlanningFixture.apply(labor, helper.getLevel(), waiting);
            helper.assertTrue(waiting.weave().vertices().containsKey(collect.id())
                    && fake.sent.equals(List.of(32L)),
                "loss of pack room must not revoke or resend an external order");
            solved = solver.solve(situation, larger, goals, List.of(), 1222);
            fake.arrived.put(0, 8);
            helper.assertTrue(!collect.readiness(helper.getLevel()).isReady(), "partial arrival keeps the same node pending");
            fake.arrived.put(0, 32);
            helper.assertTrue(collect.readiness(helper.getLevel()).isReady(), "full arrival makes the existing node available");
            helper.assertTrue(fake.sent.equals(List.of(32L)), "arrival does not send another order");
            helper.getLevel().setBlockAndUpdate(fixture.target.cell(),
                Blocks.BARREL.defaultBlockState());
            var tour = solved.schedule().tours().get(fixture.worker.resident().id());
            helper.assertTrue(tour != null && tour.nodes().size() == 2,
                "one worker must collect then deliver without an intermediate inventory");
            for (UUID nodeId : tour.nodes()) {
                var vertex = solved.weave().vertices().get(nodeId);
                var result = Commit.run(helper.getLevel(), vertex.node(), fixture.worker);
                helper.assertTrue(result instanceof Outcome.Done,
                    "both actions in the direct delivery must succeed");
                for (ItemStack made : ((Outcome.Done) result).made()) {
                    Containers.insert(fixture.worker.pack(), made);
                }
            }
            var destination = Containers
                .at(helper.getLevel(), fixture.target.cell()).orElseThrow();
            helper.assertTrue(Goods.countIn(destination, iron) == 32,
                "the arrived order must reach its destination in full");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void dispatchOrderReservesBreadAgainstOrdinaryConsumers(GameTestHelper helper) {
        withFake(helper, (fake, solver) -> {
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemStack bread = new ItemStack(Items.BREAD, 8);
            fixture.barrels().source().setItem(0, bread.copy());
            ItemSpec goods = Goods.specOf(bread);
            Stash shelf = Stash.at(fixture.source);
            Map<UUID, CollectNode> orders = new LinkedHashMap<>();
            Depot depot = depot(fixture, orders, UUID.randomUUID(), List.of(),
                List.of(new PackageNetwork.Supply(bread, 8)));
            Stock stock = new Stock(List.of(new Stock.Holding(shelf, bread)), Map.of(Stash.at(fixture.target), 2));
            Owed first = new Owed(new WorkSite.AtBlock(fixture.target), Stances.at(fixture.target), goods, 8);
            fake.busy = true;
            // Force the first delivery through Dispatch, then let a second delivery draw from ordinary stock.
            var accepted = solver.solve(dispatchSituation(fixture, stock, depot),
                fixture.crew, first.goals(), List.of(), 0);
            ColonyLabor labor = new ColonyLabor(new ColonyData(), helper.getLevel().dimension());
            PlanningFixture.apply(labor, helper.getLevel(), accepted);
            helper.assertTrue(orders.size() == 1 && orders.values().iterator().next().deferred(),
                "Dispatch accepts the order while packaging is busy");
            CollectNode order = orders.values().iterator().next();
            helper.assertTrue(accepted.weave().vertices().get(order.id()).plan().draws().stream()
                .anyMatch(draw -> draw.from().equals(Optional.of(shelf)) && draw.spec().equals(goods)
                    && draw.count() == 8), "the order owns the shelf's ordinary bread lot");

            Owed second = new Owed(new WorkSite.AtBlock(fixture.target), Stances.at(fixture.target), goods, 8);
            List<Grown> both = new ArrayList<>(first.goals());
            both.addAll(second.goals());
            var ordinary = fixture.situation(stock, List.of());
            var contested = solver.solve(ordinary, fixture.crew, both, List.of(), 20);
            helper.assertTrue(contested.weave().vertices().containsKey(first.id())
                    && !contested.weave().vertices().containsKey(second.id()) && fake.sent.isEmpty(),
                "the ordinary consumer cannot claim the bread held for the deferred order");

            fake.busy = false;
            order.tend(helper.getLevel());
            helper.assertTrue(fake.sent.equals(List.of(8L)) && fixture.source.cell().equals(fake.packedFrom),
                "Dispatch submits the reserved quantity to the same physical shelf");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void rejectedSpeculationNeverOrdersAndPartialSupplyIsNotOverstated(GameTestHelper helper) {
        withFake(helper, (fake, solver) -> {
            fake.stock = 16;
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
            Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
            UUID network = UUID.randomUUID();
            Depot depot = depot(fixture, nodes, network, List.of(), fake.supply());
            Owed delivery = new Owed(new WorkSite.AtBlock(fixture.target),
                Stances.at(fixture.target), iron, 32);
            var solved = solver.solve(dispatchSituation(fixture, shelfStock(fixture, depot.shelves()), depot), fixture.crew,
                delivery.goals(), List.of(), 0);
            ColonyLabor labor = new ColonyLabor(new ColonyData(), helper.getLevel().dimension());
            PlanningFixture.apply(labor, helper.getLevel(), solved);
            helper.assertTrue(solved.weave().vertices().isEmpty() && nodes.isEmpty() && fake.sent.isEmpty(),
                "abandoned candidates must release their reservations without ordering");
            fake.stock = 20;
            CollectNode collect = new CollectNode(fixture.source, Stances.at(fixture.source), iron,
                32, 1, 20, Optional.of(network), "home", new Eta(), Map.of(), Optional.of(orderShelf(fixture.source, fake.supply())));
            helper.assertTrue(collect.planned(helper.getLevel()).orElseThrow() == DispatchRefusal.REQUEST_REJECTED,
                "a changed supply must fail explicitly instead of claiming a full delivery");
            helper.assertTrue(fake.sent.isEmpty(), "insufficient supply must not create an ambiguous partial order");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void collectionsOrderInFullAndTakeOnlyTheirOwnParcels(GameTestHelper helper) {
        withFake(helper, fake -> {
            PackageNetwork.Parcel stray = new PackageNetwork.Parcel(List.of(new ItemStack(Items.IRON_INGOT, 10)), OptionalInt.empty());
            fake.strays.add(stray);
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
            Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
            UUID network = UUID.randomUUID();
            Depot depot = depot(fixture, nodes, network, List.of(stray), fake.supply());
            Produce eight = Produce.of(ResourceLocation.withDefaultNamespace("test"),
                new WorkSite.AtBlock(fixture.source), iron, 8, Produce.UNBOUNDED);
            Refinement.Change first = depot.options(eight, Grown.of(eight)).getFirst();
            Refinement.Change second = depot.options(eight, Grown.of(eight)).getFirst();
            helper.assertTrue(first.holds().stream().allMatch(hold -> hold.take().isEmpty())
                    && second.holds().stream().allMatch(hold -> hold.take().isEmpty()),
                "both collections are promised from the network's stock");
            CollectNode one = (CollectNode) first.replacement().nodes().getFirst();
            CollectNode two = (CollectNode) second.replacement().nodes().getFirst();
            helper.assertTrue(one.planned(helper.getLevel()).isEmpty() && two.planned(helper.getLevel()).isEmpty(),
                "both reserved tasks can be accepted");
            helper.assertTrue(fake.sent.equals(List.of(8L, 8L)),
                "each collection orders its whole count, whatever strays sit at the port");
            helper.assertTrue(!one.readiness(helper.getLevel()).isReady() && !two.readiness(helper.getLevel()).isReady(),
                "a stray parcel makes no collection ready");
            fake.arrived.put(1, 8);
            helper.assertTrue(!one.readiness(helper.getLevel()).isReady() && two.readiness(helper.getLevel()).isReady(),
                "a parcel readies only the collection that ordered it");
            Outcome taken = Commit.run(helper.getLevel(), two, fixture.worker);
            helper.assertTrue(taken instanceof Outcome.Done done
                    && done.made().stream().mapToInt(ItemStack::getCount).sum() == 8
                    && fake.arrived.isEmpty() && fake.strays.size() == 1,
                "a collection takes its own parcel whole and leaves the stray");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void strayParcelsAreClearedAndOwnedOnesKept(GameTestHelper helper) {
        withFake(helper, fake -> {
            fake.strays.add(new PackageNetwork.Parcel(List.of(new ItemStack(Items.IRON_INGOT, 10)), OptionalInt.empty()));
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
            Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
            CollectNode collect = new CollectNode(fixture.source, Stances.at(fixture.source), iron,
                4, 1, 20, Optional.of(UUID.randomUUID()), "home", new Eta(), nodes, Optional.of(orderShelf(fixture.source, fake.supply())));
            nodes.put(collect.id(), collect);
            helper.assertTrue(collect.planned(helper.getLevel()).isEmpty(), "the collection orders");
            fake.arrived.put(0, 4);
            StrayNode clear = new StrayNode(fixture.source, Stances.at(fixture.source), 1, nodes);
            helper.assertTrue(clear.readiness(helper.getLevel()).isReady(), "a parcel nobody ordered is found");
            Outcome cleared = Commit.run(helper.getLevel(), clear, fixture.worker);
            helper.assertTrue(cleared instanceof Outcome.Done done
                    && done.made().stream().mapToInt(ItemStack::getCount).sum() == 10,
                "the stray is carried off whole");
            helper.assertTrue(!clear.readiness(helper.getLevel()).isReady() && fake.arrived.get(0) == 4,
                "a parcel a collection waits on is never taken as a stray");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void aBusyNetworkDefersTheOrderInsteadOfRefusingIt(GameTestHelper helper) {
        withFake(helper, fake -> {
            fake.busy = true;
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
            Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
            CollectNode collect = new CollectNode(fixture.source, Stances.at(fixture.source), iron,
                4, 1, 20, Optional.of(UUID.randomUUID()), "home", new Eta(), nodes, Optional.of(orderShelf(fixture.source, fake.supply())));
            nodes.put(collect.id(), collect);
            helper.assertTrue(collect.planned(helper.getLevel()).isEmpty(),
                "a packager with a full queue is no reason to fail the collection");
            helper.assertTrue(fake.sent.isEmpty() && !collect.placed() && collect.deferred()
                    && !collect.readiness(helper.getLevel()).isReady(),
                "nothing is ordered while the network is busy");
            collect.tend(helper.getLevel());
            helper.assertTrue(fake.sent.isEmpty(), "a retry waits for the queue to drain");
            fake.busy = false;
            collect.tend(helper.getLevel());
            helper.assertTrue(fake.sent.equals(List.of(4L)) && collect.placed() && !collect.deferred(),
                "the deferred order is placed once the network has room");
            collect.tend(helper.getLevel());
            helper.assertTrue(fake.sent.size() == 1, "a placed order is never placed again");
            fake.arrived.put(0, 4);
            helper.assertTrue(collect.readiness(helper.getLevel()).isReady()
                    && Commit.run(helper.getLevel(), collect, fixture.worker) instanceof Outcome.Done,
                "the deferred order is collected when it arrives");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void anOrderWhoseWorkWasDroppedIsAdoptedNotOrderedAgain(GameTestHelper helper) {
        withFake(helper, fake -> {
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
            Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
            UUID network = UUID.randomUUID();
            Depot depot = depot(fixture, nodes, network, List.of(), fake.supply());
            Produce six = Produce.of(ResourceLocation.withDefaultNamespace("test"),
                new WorkSite.AtBlock(fixture.source), iron, 6, Produce.UNBOUNDED);
            Refinement.Change first = depot.options(six, Grown.of(six)).getFirst();
            helper.assertTrue(first.holds().stream().allMatch(hold -> hold.take().isEmpty()), "the first is promised");
            CollectNode sent = (CollectNode) first.replacement().nodes().getFirst();
            helper.assertTrue(sent.planned(helper.getLevel()).isEmpty() && fake.sent.equals(List.of(6L)),
                "the first collection orders");
            first.holds().forEach(hold -> hold.release(Ending.REVOKED));
            fake.arrived.put(0, 6);
            PackageNetwork.Parcel parcel = fake.parcels().getFirst();
            helper.assertTrue(nodes.get(sent.id()) == sent && sent.adrift()
                    && !StrayNode.stray(nodes, fixture.source, parcel),
                "a dropped collection's order stays spoken for instead of turning stray");
            Produce reserved = Produce.of(ResourceLocation.withDefaultNamespace("test"),
                new WorkSite.AtBlock(fixture.source), named(iron), 6, Produce.UNBOUNDED);
            helper.assertTrue(depot.options(reserved, Grown.of(reserved)).isEmpty()
                    && nodes.get(sent.id()) == sent && sent.adrift() && fake.arrived.get(0) == 6
                    && fake.sent.equals(List.of(6L)),
                "an ordinary parcel stays with its old order instead of being adopted for overlapping named"
                    + " goods, and refusing adoption sends no duplicate request");
            Refinement.Change second = depot.options(six, Grown.of(six)).getFirst();
            CollectNode adopter = (CollectNode) second.replacement().nodes().getFirst();
            helper.assertTrue(second.holds().stream().allMatch(hold -> hold.take().isEmpty())
                    && !nodes.containsKey(sent.id()) && nodes.get(adopter.id()) == adopter,
                "the next collection adopts the order in place of the dropped one");
            helper.assertTrue(adopter.planned(helper.getLevel()).isEmpty() && fake.sent.equals(List.of(6L)),
                "adopting an order never orders again");
            helper.assertTrue(adopter.readiness(helper.getLevel()).isReady()
                    && Commit.run(helper.getLevel(), adopter, fixture.worker) instanceof Outcome.Done done
                    && done.made().stream().mapToInt(ItemStack::getCount).sum() == 6 && nodes.isEmpty(),
                "the adopted parcel is collected whole");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void anUnadoptedOrderTurnsStrayInTime(GameTestHelper helper) {
        withFake(helper, fake -> {
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
            Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
            CollectNode collect = new CollectNode(fixture.source, Stances.at(fixture.source), iron,
                4, 1, 20, Optional.of(UUID.randomUUID()), "home", new Eta(), nodes, Optional.of(orderShelf(fixture.source, fake.supply())));
            nodes.put(collect.id(), collect);
            helper.assertTrue(collect.planned(helper.getLevel()).isEmpty() && !collect.expired(0),
                "a collection in work never expires");
            collect.setAdrift();
            helper.assertTrue(!collect.expired(100) && !collect.expired(100 + CollectNode.ADRIFT_TICKS),
                "an adrift order waits to be adopted");
            helper.assertTrue(collect.expired(101 + CollectNode.ADRIFT_TICKS),
                "an order nobody adopts is let go");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void takesAndOrdersAreCountedOnOneTally(GameTestHelper helper) {
        PlanningFixture fixture = new PlanningFixture(helper);
        ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
        Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
        UUID network = UUID.randomUUID();
        Depot depot = depot(fixture, nodes, network, List.of(),
            List.of(new PackageNetwork.Supply(new ItemStack(Items.IRON_INGOT), 64)), true, 64);
        Produce asked = Produce.of(ResourceLocation.withDefaultNamespace("test"),
            new WorkSite.AtBlock(fixture.target), iron, 48, Produce.UNBOUNDED);
        List<Refinement.Change> offered = depot.options(asked, Grown.of(asked));
        helper.assertTrue(offered.size() == 2
                && offered.get(0).replacement().nodes().getFirst() instanceof TakeNode take && take.count() == 48
                && offered.get(1).replacement().nodes().getFirst() instanceof CollectNode order && order.count() == 48,
            "a kept network offers its goods both by hand and by order");
        helper.assertTrue(offered.get(0).holds().stream().allMatch(hold -> hold.take().isEmpty()),
            "the take is promised");
        List<Refinement.Change> rest = depot.options(asked, Grown.of(asked));
        helper.assertTrue(rest.size() == 2 && rest.stream().allMatch(change ->
                change.replacement().nodes().getFirst().spec().gives().getFirst().count() == 16),
            "what a take promised is gone from what an order may promise");
        helper.assertTrue(rest.get(1).holds().stream().allMatch(hold -> hold.take().isEmpty())
                && depot.options(asked, Grown.of(asked)).isEmpty(),
            "an order and a take together spend the network's stock once");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void aNetworkContainerIsTakenFromByHandWithNoOneAtTheDesk(GameTestHelper helper) {
        withFake(helper, (fake, solver) -> {
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
            Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
            Depot depot = depot(fixture, nodes, UUID.randomUUID(), List.of(), fake.supply(), false, fake.stock);
            Owed delivery = new Owed(new WorkSite.AtBlock(fixture.target), Stances.at(fixture.target), iron, 32);
            var solved = solver.solve(dispatchSituation(fixture, shelfStock(fixture, depot.shelves()), depot), fixture.crew, delivery.goals(), List.of(), 0);
            ColonyLabor labor = new ColonyLabor(new ColonyData(), helper.getLevel().dimension());
            PlanningFixture.apply(labor, helper.getLevel(), solved);
            TakeNode take = solved.weave().vertices().values().stream()
                .filter(vertex -> vertex.node() instanceof TakeNode).map(vertex -> (TakeNode) vertex.node())
                .findFirst().orElse(null);
            helper.assertTrue(take != null && take.count() == 32 && fake.sent.isEmpty(),
                "with no one at the desk the goods are fetched by hand, and nothing is ordered");
            helper.assertTrue(Commit.run(helper.getLevel(), take, fixture.worker) instanceof Outcome.Done done
                    && done.made().stream().mapToInt(ItemStack::getCount).sum() == 32 && fake.stock == 32,
                "the take lifts its goods out of the container");
            fake.stock = 0;
            TakeNode again = new TakeNode(fixture.source, Stances.at(fixture.source), iron, 8, 1, UUID.randomUUID());
            helper.assertTrue(Commit.run(helper.getLevel(), again, fixture.worker) instanceof Outcome.Failed,
                "a container emptied by the network fails the take, so the plan looks again");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void theContainerNearestTheCrewIsTakenFromAndTakenFromAgainWhenTheyMove(GameTestHelper helper) {
        withFake(helper, (fake, solver) -> {
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
            Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
            UUID network = UUID.randomUUID();
            // One container behind the hand, further from the delivery than another on the far side of it.
            var near = fixture.source.at(fixture.source.cell().offset(-30, 0, 0));
            var far = fixture.source.at(fixture.source.cell().offset(30, 0, 0));
            ItemSpec shelved = Goods.specOf(new ItemStack(Items.IRON_INGOT));
            Depot depot = new Depot(UUID.randomUUID(), new WorkSite.AtBlock(near),
                new Tally(network, List.of(new PackageNetwork.Supply(new ItemStack(Items.IRON_INGOT), 128)), 0, false,
                    nodes, new LinkedHashMap<>()),
                List.of(),
                List.of(new Depot.Shelf(near, Stances.at(near), Map.of(shelved, 64L)),
                    new Depot.Shelf(far, Stances.at(far), Map.of(shelved, 64L))),
                new Eta(), 1);
            Owed delivery = new Owed(new WorkSite.AtBlock(fixture.target), Stances.at(fixture.target), iron, 32);
            var situation = dispatchSituation(fixture, shelfStock(fixture, depot.shelves()), depot);
            var hand = fixture.crew.hands().getFirst();
            var there = new Crew(List.of(new Crew.Hand(hand.who(), near, hand.packCells(), hand.packCapacity(),
                hand.pace(), hand.licences(), hand.tools(), Optional.empty())));
            var solved = solver.solve(situation, there, delivery.goals(), List.of(), 0);
            helper.assertTrue(taken(solved).equals(List.of(near)),
                "the hand takes from the container it stands by, though another is nearer the delivery");
            var moved = new Crew(List.of(new Crew.Hand(hand.who(), far, hand.packCells(), hand.packCapacity(),
                hand.pace(), hand.licences(), hand.tools(), Optional.empty())));
            solved = solver.solve(situation, moved, delivery.goals(), List.of(), 20);
            helper.assertTrue(taken(solved).equals(List.of(far)),
                "once the hand stands by the other container, the take moves there before it is begun");
            solved = solver.solve(situation, moved, delivery.goals(), List.of(), 40);
            helper.assertTrue(taken(solved).equals(List.of(far)) && depot.tally().taking().size() == 1,
                "the take stays put while the hand does, and is promised once");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void goodsAreSentByHandWhenThatBeatsCarryingThem(GameTestHelper helper) {
        withFake(helper, (fake, solver) -> {
            PlanningFixture fixture = new PlanningFixture(helper);
            ItemSpec iron = ItemSpec.of(ResourceLocation.withDefaultNamespace("iron_ingot"));
            Map<UUID, CollectNode> nodes = new LinkedHashMap<>();
            // The iron lies in a store sixty blocks off, with a packager and its port beside it; the port it reaches
            // is at the store the iron is wanted in, where someone is to collect it.
            var far = fixture.target.at(fixture.target.cell().offset(60, 0, 0));
            var packager = far.at(far.cell().offset(0, 0, 1));
            var port = far.at(far.cell().offset(0, 1, 1));
            NetworkSnapshot.Port there = new NetworkSnapshot.Port("near", true, List.of(), Optional.empty(), 0);
            Counter counter = new Counter(UUID.randomUUID(), new WorkSite.AtBlock(packager),
                List.of(new Counter.Desk(packager, Stances.at(packager), port,
                    List.of(new Depot.Dock(fixture.target, Stances.at(fixture.target), there, 0, true)))),
                nodes, new Eta(), (level, from, to, parcel, collect) -> fake.adapter().send(level, from.block(level),
                    parcel), 1);
            Owed delivery = new Owed(new WorkSite.AtBlock(fixture.target), Stances.at(fixture.target), iron, 32);
            Stock stock = new Stock(List.of(new Stock.Holding(new Stash(far), new ItemStack(Items.IRON_INGOT, 64))),
                Map.of(new Stash(fixture.target), 2, new Stash(far), 0));
            Stands stands = Stands.building().container(new Stash(far), Set.of(new Stand(far)))
                .container(new Stash(fixture.target), Set.of(new Stand(fixture.target))).done();
            var post = new TransportPublication(1, List.of(new TransportPublication.Entry(Counter.ID,
                helper.getLevel().dimension(), new TransportPublication.Offering(counter,
                    new TransportSnapshot(1, 0, TransportTravel.UNKNOWN, List.of()), true))));
            Crew.Hand packer = fixture.crew.hands().getFirst();
            Crew.Hand collector = new PlanningFixture(helper).crew.hands().getFirst();
            Crew crew = new Crew(List.of(
                new Crew.Hand(packer.who(), far, 6, 6, 1, packer.licences(), List.of(), Optional.empty()),
                new Crew.Hand(collector.who(), fixture.target, 6, 6, 1, collector.licences(), List.of(),
                    Optional.empty())));
            var solved = solver.solve(new Situation(fixture.ways, stock, List.of(counter.adrift()), stands, () -> post,
                0), crew, delivery.goals(), List.of(), 0);
            ColonyLabor labor = new ColonyLabor(new ColonyData(), helper.getLevel().dimension());
            PlanningFixture.apply(labor, helper.getLevel(), solved);
            PackNode pack = solved.weave().vertices().values().stream()
                .filter(vertex -> vertex.node() instanceof PackNode).map(vertex -> (PackNode) vertex.node())
                .findFirst().orElse(null);
            helper.assertTrue(pack != null && pack.collection().byHand() && nodes.containsKey(pack.collection().id()),
                "the iron is packed by the store and sent, not walked sixty blocks");
            helper.assertTrue(fake.sent.isEmpty() && !pack.collection().placed(),
                "nothing is asked of any network, and nothing is waited on before it is sent");
            Containers.insert(fixture.worker.pack(), new ItemStack(Items.IRON_INGOT, 32));
            helper.assertTrue(Commit.run(helper.getLevel(), pack, fixture.worker) instanceof Outcome.Done
                    && fake.posted.size() == 1 && pack.collection().placed(),
                "the packed parcel leaves from the port and is waited on from then");
            CollectNode collect = pack.collection();
            fake.arrived.put(collect.handOrder(), 32);
            helper.assertTrue(collect.readiness(helper.getLevel()).isReady()
                    && Commit.run(helper.getLevel(), collect, fixture.worker) instanceof Outcome.Done done
                    && done.made().stream().mapToInt(ItemStack::getCount).sum() == 32,
                "the parcel is collected whole at the far end by its own number");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void parcelsOnTheBooksOutlastASave(GameTestHelper helper) {
        var level = helper.getLevel();
        Mailroom kept = new Mailroom();
        Mailroom.Consignment one = new Mailroom.Consignment(UUID.randomUUID(), -7, UUID.randomUUID(),
            io.github.izakyl.folkways.core.world.api.WorldPos.of(level, new BlockPos(1, 2, 3)),
            io.github.izakyl.folkways.core.world.api.WorldPos.of(level, new BlockPos(4, 5, 6)),
            Optional.of(UUID.randomUUID()), "Alpha");
        kept.take(one);
        Mailroom loaded = new Mailroom();
        loaded.load(io.github.izakyl.folkways.core.base.persist.Reader.of(kept.save()));
        helper.assertTrue(loaded.all().equals(List.of(one)), "a booking is read back as it was kept");
        Mailroom.Consignment unbooked = one.booked(Optional.empty());
        helper.assertTrue(unbooked.train().isEmpty() && !unbooked.boards(one.train().get(), "Alpha")
                && one.boards(one.train().get(), "Alpha") && !one.boards(one.train().get(), "Beta"),
            "a parcel goes aboard only the train it is booked on, at the station it was booked from");
        helper.assertTrue(loaded.holds(one.from(), -7) && !loaded.holds(one.to(), -7) && loaded.ofOrder(-7).size() == 1,
            "the books find a parcel by its order and the postbox it waits in");
        helper.succeed();
    }

    // Runs the test against a stand-in network, putting the real one back however it ends.
    private static void withFake(GameTestHelper helper, Consumer<Network> test) {
        withFake(helper, (fake, solver) -> test.accept(fake));
    }

    private static void withFake(GameTestHelper helper, BiConsumer<Network, PlanningFixture.Rounds> test) {
        PackageNetwork original = PackageNetworks.get();
        Network fake = new Network();
        PackageNetworks.install(fake.adapter());
        PlanningFixture.Rounds solver = new PlanningFixture.Rounds();
        try {
            test.accept(fake, solver);
        } finally {
            solver.closed();
            PackageNetworks.install(original);
        }
        helper.succeed();
    }

    private static ItemSpec named(ItemSpec spec) {
        return spec.withComponents(DataComponentMap.builder()
            .set(DataComponents.CUSTOM_NAME, Component.literal("Reserved")).build());
    }

    private static List<io.github.izakyl.folkways.core.world.api.WorldPos> taken(io.github.izakyl.folkways.core.plan.internal.Planned solved) {
        return solved.weave().vertices().values().stream()
            .filter(vertex -> vertex.node() instanceof TakeNode)
            .map(vertex -> ((TakeNode) vertex.node()).container()).toList();
    }

    // A network with one pick-up point at the fixture's source and a desk kept, as the depot reads it.
    private static Depot depot(PlanningFixture fixture, Map<UUID, CollectNode> nodes, UUID network,
                               List<PackageNetwork.Parcel> parcels, List<PackageNetwork.Supply> supply) {
        NetworkSnapshot.Port port = new NetworkSnapshot.Port("home", true, parcels, Optional.of(network), 20);
        return new Depot(UUID.randomUUID(), new WorkSite.AtBlock(fixture.source),
            new Tally(network, supply, 0, true, nodes, new LinkedHashMap<>()),
            List.of(new Depot.Dock(fixture.source, Stances.at(fixture.source), port, 20, true)),
            List.of(orderShelf(fixture.source, supply)),
            new Eta(), 1);
    }

    // The same network with a container at the fixture's source holding `shelved` iron, kept or not.
    private static Depot depot(PlanningFixture fixture, Map<UUID, CollectNode> nodes, UUID network,
                               List<PackageNetwork.Parcel> parcels, List<PackageNetwork.Supply> supply,
                               boolean manned, long shelved) {
        Depot plain = depot(fixture, nodes, network, parcels, supply);
        return new Depot(plain.key(), plain.site(), new Tally(network, supply, 0, manned, nodes, new LinkedHashMap<>()),
            plain.docks(),
            List.of(new Depot.Shelf(fixture.source, Stances.at(fixture.source),
                Map.of(Goods.specOf(new ItemStack(Items.IRON_INGOT)), shelved))),
            plain.eta(), plain.reachTicks());
    }

    private static Depot.Shelf orderShelf(WorldPos source, List<PackageNetwork.Supply> supply) {
        Map<ItemSpec, Long> held = new LinkedHashMap<>();
        supply.forEach(lot -> held.merge(Goods.specOf(lot.item()), lot.count(), Long::sum));
        return new Depot.Shelf(source, Stash.at(source), Optional.empty(), held,
            InventoryFeedback.NONE, Optional.empty());
    }

    private static Situation dispatchSituation(PlanningFixture fixture, Stock stock, Depot depot) {
        Stands stands = Stands.building()
            .container(Stash.at(fixture.target), Set.of(new Stand(fixture.target))).done();
        return new Situation(fixture.ways, stock, List.of(depot), stands);
    }

    private static Stock shelfStock(PlanningFixture fixture, List<Depot.Shelf> shelves) {
        List<Stock.Holding> held = shelves.stream().flatMap(shelf -> shelf.held().entrySet().stream()
            .map(lot -> new Stock.Holding(shelf.stash(), Goods.display(lot.getKey()), lot.getValue()))).toList();
        return new Stock(held, Map.of(Stash.at(fixture.target), 2));
    }

    private static final class Network {
        long stock = 64;
        BlockPos packedFrom;
        boolean busy;
        final Map<Integer, Integer> arrived = new LinkedHashMap<>();
        final List<PackageNetwork.Parcel> strays = new ArrayList<>();
        final List<Long> sent = new ArrayList<>();
        final List<ItemStack> posted = new ArrayList<>();

        List<PackageNetwork.Parcel> parcels() {
            List<PackageNetwork.Parcel> here = new ArrayList<>(strays);
            arrived.forEach((order, count) -> here.add(
                new PackageNetwork.Parcel(List.of(new ItemStack(Items.IRON_INGOT, count)), OptionalInt.of(order))));
            return here;
        }

        List<PackageNetwork.Supply> supply() {
            return List.of(new PackageNetwork.Supply(new ItemStack(Items.IRON_INGOT), stock));
        }

        PackageNetwork adapter() {
            return Proxies.of(PackageNetwork.class, (proxy, method, args) -> switch (method.getName()) {
                case "isPort", "portOpen" -> true;
                case "busy" -> busy;
                case "summaryOf" -> supply();
                case "mails" -> false;
                case "pack" -> Optional.of(new ItemStack(Items.PAPER));
                case "send" -> posted.add((ItemStack) args[2]);
                case "takeOut" -> {
                    long count = (long) args[3];
                    if (count > stock) {
                        yield List.of();
                    }
                    stock -= count;
                    yield List.of(new ItemStack(Items.IRON_INGOT, (int) count));
                }
                case "parcelsAt" -> parcels();
                case "collectFrom" -> {
                    Integer count = arrived.remove((int) args[2]);
                    yield count == null ? List.of() : List.of(new ItemStack(Items.IRON_INGOT, count));
                }
                case "clearOne" -> {
                    @SuppressWarnings("unchecked")
                    Predicate<PackageNetwork.Parcel> stray = (Predicate<PackageNetwork.Parcel>) args[2];
                    Optional<PackageNetwork.Parcel> found = parcels().stream().filter(stray).findFirst();
                    found.ifPresent(parcel -> {
                        strays.remove(parcel);
                        parcel.order().ifPresent(arrived::remove);
                    });
                    yield found.map(PackageNetwork.Parcel::contents);
                }
                case "requestFrom" -> {
                    long count = (long) args[5];
                    if (count > stock) {
                        yield OptionalInt.empty();
                    }
                    packedFrom = (BlockPos) args[2];
                    sent.add(count);
                    yield OptionalInt.of(sent.size() - 1);
                }
                default -> throw new AssertionError("unexpected network call: " + method.getName());
            });
        }
    }
}
