package io.github.izakyl.folkways.vanilla.droppod;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroups;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfile;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysItems;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.PersonalSupply;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class SquadResupplyTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SquadResupplyTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 500)
    public static void selectedMemberFetchesFromPodAboveSealedHomeStore(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());

        // The roof is the squad's island. The barrel is five blocks directly below the member.
        for (var cell : BlockPos.betweenClosed(1, 0, 1, 9, 4, 9)) {
            if (cell.getY() == 0 || cell.getX() == 1 || cell.getX() == 9 || cell.getZ() == 1 || cell.getZ() == 9) {
                helper.setBlock(cell, Blocks.STONE);
            }
        }
        for (var cell : BlockPos.betweenClosed(1, 5, 1, 18, 5, 9)) {
            helper.setBlock(cell, Blocks.STONE);
        }
        var home = helper.absolutePos(new BlockPos(5, 1, 5));
        level.setBlockAndUpdate(home, Blocks.BARREL.defaultBlockState());
        var barrel = Containers.at(level, home).orElseThrow();
        barrel.setItem(0, new ItemStack(Items.ARROW, 16));
        var store = WorldPos.of(level, home);
        colony.stores(PersonContent.ID, level.dimension(), List.of(store));

        var member = resident(helper, colony, home.above(5));
        var hauler = resident(helper, colony, home.west(2));
        var landing = member.blockPosition().east(10);
        var nearby = resident(helper, colony, landing.north(2));
        var selection = CombatSelectionOwnership.of(colony);
        var keeper = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "supply_keeper"));
        keeper.moveTo(member.position());
        keeper.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.of(colony.id()));
        keeper.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(FolkwaysItems.COLONY_BOOK.get()));
        Charters.keep(colony, Charter.founded("Supply squad", keeper.getUUID()));
        UnitGroups.of(colony).stopSelection(List.of(member));
        selection.select(keeper, List.of(member.id()));
        selection.bindGroup(keeper, 0);

        var start = landing.above(2);
        var pod = DropPodEntity.createDocked(level, start, PodBlock.Kind.SUPPLY, "");
        pod.owner(colony.id());
        pod.supplies().setItem(0, new ItemStack(Items.ARROW, 16));
        pod.launch(Vec3.atBottomCenterOf(start), new Vec3(0, -3, 0), WorldPos.of(level, start));
        pod.tick();
        var labor = new LaborFixture(colony, level);
        Cleanup.on(helper, () -> {
            labor.close();
            pod.discard();
            member.discard();
            hauler.discard();
            nearby.discard();
            colony.raze();
        });
        helper.assertTrue(pod.landed() && pod.supplies().countItem(Items.ARROW) == 16, "landing leaves stock intact");
        helper.onEachTick(() -> {
            labor.tick();
            helper.assertTrue(selection.reserved(member.id()), "the member remains under squad control");
            for (var other : List.of(hauler, nearby)) {
                helper.assertTrue(other.pack().count(Items.ARROW) == 0 && labor.route(other).stream()
                    .noneMatch(node -> node.spec().site().equals(WorkSite.on(member))),
                    "neither hauler takes arrows or receives the member's delivery");
            }
            helper.assertValueEqual(barrel.countItem(Items.ARROW), 16, "the nearer home stock stays untouched");
        });
        var roof = WorldPos.of(level, member.blockPosition());
        var inside = WorldPos.of(level, hauler.blockPosition());
        var crate = WorldPos.of(level, landing);
        var owner = ResourceLocation.fromNamespaceAndPath("folkways_test", "quiver");
        var refill = NodeSpec.of(UUID.randomUUID(), owner, WorkSite.on(member), Stances.WHEREVER, Workload.Once.of(0))
            .needs(new Need(ItemSpec.of(Items.ARROW), 3, true)).done();
        var quiver = new PersonalSupply() {
            int arrows;

            public NodeSpec spec() {
                return refill;
            }

            public Outcome commit(ServerLevel world, Worker who) {
                helper.assertValueEqual(who.resident().id(), member.id(), "the member fills their own quiver");
                arrows += who.supplied().stream().filter(stack -> stack.is(Items.ARROW)).mapToInt(ItemStack::getCount).sum();
                return Outcome.done();
            }
        };
        helper.startSequence().thenWaitUntil(() -> {
            var graph = ColonyWays.published(colony.id(), level);
            helper.assertTrue(graph.isPresent(), "the colony publishes its ways");
            var ways = graph.orElseThrow();
            ways.journey(hauler.resident(), inside, Set.of(WorldPos.of(level, home.east(2))));
            ways.journey(member.resident(), roof, Set.of(crate));
            var island = ways.island(roof);
            helper.assertTrue(island != null && island.equals(ways.island(crate))
                && ways.island(inside) != null && !island.equals(ways.island(inside)), "two known islands");
            var stock = colony.inventory().snapshot();
            for (var source : List.of(store, crate)) {
                helper.assertTrue(stock.store(source).filter(s -> s.labor() && !s.entries().isEmpty()).isPresent(),
                    "both stores offer real stock before the request " + source);
            }
        }).thenExecute(() -> {
            var profiles = EquipmentProfiles.of(colony);
            var profile = profiles.add(profiles.create("Squad kit").id(),
                EquipmentProfile.Entry.carried(ItemSpec.of(Items.ARROW), 8, 8));
            profiles.assign(List.of(member.id()), Optional.of(profile.id()));
        }).thenWaitUntil(() -> helper.assertValueEqual(member.pack().count(Items.ARROW), 8,
            "squad member collects eight arrows at " + member.blockPosition() + " " + labor.diagnosis()))
            .thenExecute(() -> {
                helper.assertTrue(member.distanceToSqr(pod) < 36, "the member walked to the pod");
                helper.assertValueEqual(pod.supplies().countItem(Items.ARROW), 8, "only the requested arrows moved");
                colony.submit(owner, level.dimension(), Grown.of(quiver), (id, how) -> { });
            }).thenWaitUntil(() -> helper.assertValueEqual(quiver.arrows, 3, "the add-on receives its supplies"))
            .thenExecute(() -> {
                helper.assertValueEqual(pod.supplies().countItem(Items.ARROW), 5, "the receipt drew from the pod");
                helper.assertValueEqual(member.pack().count(Items.ARROW), 8, "receipt goods did not enter the pack");
            }).thenSucceed();
    }

    private static ResidentEntity resident(GameTestHelper helper, Colony colony, BlockPos at) {
        var level = helper.getLevel();
        var body = PersonBody.RESIDENT.get().create(level);
        body.moveTo(Vec3.atBottomCenterOf(at));
        helper.assertTrue(level.addFreshEntity(body), "resident spawned");
        colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
        body.joinColony(colony.id());
        colony.entered(body);
        return body;
    }
}
