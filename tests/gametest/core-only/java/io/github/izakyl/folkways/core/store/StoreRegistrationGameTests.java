package io.github.izakyl.folkways.core.store;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities;
import io.github.izakyl.folkways.core.front.engine.colony.MemberToggle;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.shell.golems.domain.GolemContent;
import io.github.izakyl.folkways.core.shell.golems.resident.GolemKinds;
import io.github.izakyl.folkways.core.store.api.ColonyStores;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.testing.Levels;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Core alone registers an ordinary chest as a store, and its residents put goods away there and fetch them again. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StoreRegistrationGameTests {
    private static final ResourceLocation OWNER =
        ResourceLocation.fromNamespaceAndPath("folkways_core", "store_registration_test");
    private static final int LOAD = 8;

    private StoreRegistrationGameTests() {
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(StoreRegistrationGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void aGolemFillsAndDrawsFromAChestRegisteredWithoutVanilla(GameTestHelper helper) {
        helper.assertFalse(ModList.get().isLoaded("folkways_vanilla"), "Core runs alone");
        ServerLevel level = helper.getLevel();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 7; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        BlockPos cell = helper.absolutePos(new BlockPos(7, 1, 3));
        level.setBlockAndUpdate(cell, Blocks.CHEST.defaultBlockState());
        WorldPos store = WorldPos.of(level, cell);
        var chest = Containers.at(level, cell).orElseThrow();

        var colony = Colonies.mint(level.getServer());
        Levels.first(colony, Vocations.HAULING);
        Levels.hours(colony, GroupTree.COLONY, Optional.of(WorkingHours.FLEXIBLE));
        Mob golem = (Mob) BuiltInRegistries.ENTITY_TYPE.get(GolemKinds.HUMANOID_GOLEM.id()).create(level);
        golem.moveTo(helper.absolutePos(new BlockPos(4, 1, 3)).getBottomCenter());
        level.addFreshEntity(golem);
        colony.hold(GolemContent.BODY, Claimed.Entity.of(golem)).orElseThrow();
        LaborFixture labor = new LaborFixture(colony, level);
        AtomicBoolean running = new AtomicBoolean(true);
        Cleanup.on(helper, () -> {
            running.set(false);
            labor.close();
            golem.discard();
            colony.raze();
        });

        var player = FakePlayerFactory.getMinecraft(level);
        helper.assertTrue(MemberToggle.toggleAt(level, colony, cell, player).refusal().isEmpty(),
            "the book registers a chest");
        var claim = colony.claimAt(store).orElseThrow();
        helper.assertValueEqual(claim.owner(), ColonyStores.ID, "the chest is held as a store");
        helper.assertValueEqual(colony.storesIn(level.dimension()), List.of(store), "the colony's work is offered it");

        ItemEntity loose = new ItemEntity(level, cell.getX() - 4.5, cell.getY(), cell.getZ() + 0.5,
            new ItemStack(Items.OAK_PLANKS, LOAD));
        loose.setDeltaMovement(0, 0, 0);
        level.addFreshEntity(loose);
        labor.leftLoose(loose);
        Cleanup.on(helper, loose::discard);
        AtomicInteger used = new AtomicInteger();
        helper.onEachTick(() -> {
            if (running.get()) {
                labor.tick();
            }
        });
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(chest.countItem(Items.OAK_PLANKS) == LOAD,
                "loose goods are hauled into the store; diagnosis=" + labor.diagnosis()))
            .thenExecute(() -> {
                helper.assertFalse(HeldFacilities.find(colony, claim.id()).orElseThrow().lines(level, Map.of())
                    .isEmpty(), "its card tells what it holds");
                colony.submit(OWNER, level.dimension(), Grown.of(use(helper, new BlockPos(13, 1, 3), used)),
                    (id, ending) -> { });
            })
            .thenWaitUntil(() -> helper.assertTrue(used.get() == LOAD && chest.countItem(Items.OAK_PLANKS) == 0,
                "work elsewhere draws its goods from the store; diagnosis=" + labor.diagnosis()))
            .thenExecute(() -> {
                helper.assertTrue(MemberToggle.toggleAt(level, colony, cell, player).refusal().isEmpty(),
                    "the book lets the chest go");
                helper.assertTrue(colony.claimAt(store).isEmpty() && colony.storesIn(level.dimension()).isEmpty(),
                    "a chest let go is no store");
            })
            .thenSucceed();
    }

    private static Node use(GameTestHelper helper, BlockPos where, AtomicInteger used) {
        WorldPos at = WorldPos.of(helper.getLevel(), helper.absolutePos(where));
        NodeSpec spec = NodeSpec.of(UUID.randomUUID(), OWNER, new WorkSite.AtBlock(at), Stances.at(at),
            Workload.Once.of(1)).needs(new Need(ItemSpec.of(Items.OAK_PLANKS), LOAD, true)).done();
        return new Node() {
            @Override
            public NodeSpec spec() {
                return spec;
            }

            @Override
            public Outcome commit(ServerLevel world, Worker worker) {
                used.addAndGet(worker.supplied().stream().mapToInt(ItemStack::getCount).sum());
                return Outcome.done();
            }
        };
    }
}
