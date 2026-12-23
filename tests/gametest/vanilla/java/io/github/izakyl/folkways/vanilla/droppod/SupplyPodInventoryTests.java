package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.inventory.api.InventorySnapshot;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.inventory.internal.InventoryObservations;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class SupplyPodInventoryTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SupplyPodInventoryTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 160)
    public static void tubesReloadIndependently(GameTestHelper helper) {
        PodReloadFixture.run(helper);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void landedStoreDisappearsWithThePod(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var other = Colonies.mint(level.getServer());
        Cleanup.on(helper, other::raze);
        BlockPos landing = helper.absolutePos(new BlockPos(2, 1, 2));
        level.setBlockAndUpdate(landing.below(), Blocks.STONE.defaultBlockState());
        BlockPos start = landing.above(2);
        var pod = DropPodEntity.createDocked(level, start, PodBlock.Kind.SUPPLY, "");
        Cleanup.on(helper, pod::discard);
        pod.owner(colony.id());
        pod.supplies().setItem(0, new ItemStack(Items.BREAD, 4));
        pod.launch(Vec3.atBottomCenterOf(start), new Vec3(0, -3, 0), WorldPos.of(level, start));
        InventoryObservations.publish(colony, level);
        helper.assertTrue(colony.inventory().snapshot().stores().isEmpty(), "airborne supplies are unavailable");

        pod.tick();
        helper.assertTrue(pod.landed(), "the pod reached the floor");
        var at = WorldPos.of(level, landing);
        InventoryObservations.publish(colony, level);
        var store = colony.inventory().snapshot().store(at).orElseThrow();
        helper.assertTrue(store.labor() && store.state() == InventorySnapshot.State.OBSERVED
            && store.entries().stream().anyMatch(entry -> entry.prototype().is(Items.BREAD) && entry.count() == 4)
            && !store.approach().taking().isEmpty(), "the landed cargo is accessible to workers");
        helper.assertTrue(StoreAccess.at(level, landing).isPresent(), "the pod has a live transfer port");
        InventoryObservations.publish(other, level);
        helper.assertTrue(other.inventory().snapshot().store(at).isEmpty(), "only the launcher's colony sees the store");

        helper.assertTrue(!pod.supplyOpen() && pod.liftOffset(0) == 0, "the closed pod hits the ground");
        for (int i = 0; i < 2; i++) pod.tick();
        float buried = pod.liftOffset(0);
        helper.assertTrue(buried < -1.8f && !pod.supplyOpen(), "the pod sinks before opening");
        for (int i = 0; i < 4; i++) pod.tick();
        helper.assertTrue(pod.supplyOpen() && pod.liftOffset(0) == buried, "the store opens underground");
        for (int i = 0; i < 10; i++) pod.tick();
        helper.assertTrue(pod.liftOffset(0) == 3 / 16f && pod.position().equals(Vec3.atBottomCenterOf(landing)),
            "the store rises to the surface without moving its inventory");
        pod.discard();
        InventoryObservations.publish(colony, level);
        helper.assertTrue(colony.inventory().snapshot().store(at).isEmpty() && StoreAccess.at(level, landing).isEmpty(),
            "despawning the pod removes both stock and the transfer port");
        helper.succeed();
    }
}
