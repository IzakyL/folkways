package io.github.izakyl.folkways.vanilla.shiproom;

import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ShipRoomGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ShipRoomGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 500)
    public static void winchLiftsResident(GameTestHelper helper) {
        WinchFixture.run(helper);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 160)
    public static void tubesReloadIndependently(GameTestHelper helper) {
        PodReloadFixture.run(helper);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void lookoutMeasuresClearance(GameTestHelper helper) {
        var level = helper.getLevel();
        var base = helper.absolutePos(new BlockPos(3, 1, 3));
        level.setBlockAndUpdate(base, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(base.above(4), ShipRoomContent.SPOTTING_SCOPE.get().defaultBlockState());
        var anchor = WorldPos.of(level, base.above(4));
        var owner = ResourceLocation.parse("folkways_vanilla:lookout");
        var scope = Controls.signals(level, anchor, owner).getFirst();
        assertReadOnly(helper, scope, "lookout");
        helper.assertTrue(scope.readings().get("reach").read(level).orElseThrow().equals(Value.of(99)),
            "three metres above the surface add three metres of reach");
        level.setBlockAndUpdate(base.above(3), Blocks.STONE.defaultBlockState());
        var lowered = Controls.signals(level, anchor, owner).getFirst();
        helper.assertTrue(lowered.readings().get("reach").read(level).orElseThrow().equals(Value.of(96)),
            "a scope at ground level has base reach");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void cargoReportsTheWholeVaultOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        var base = helper.absolutePos(new BlockPos(3, 1, 3));
        var vault = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:item_vault")).defaultBlockState()
            .setValue(BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.X);
        level.setBlockAndUpdate(base, vault);
        level.setBlockAndUpdate(base.east(), vault);
        var owner = ResourceLocation.parse("folkways_vanilla:cargo_hold");
        helper.startSequence().thenWaitUntil(() -> {
            var first = Controls.signals(level, WorldPos.of(level, base), owner);
            var second = Controls.signals(level, WorldPos.of(level, base.east()), owner);
            helper.assertTrue(first.size() + second.size() == 1, "one controller after the vault connects");
        }).thenExecute(() -> {
            var anchor = WorldPos.of(level, base);
            if (Controls.signals(level, anchor, owner).isEmpty()) anchor = WorldPos.of(level, base.east());
            var hold = Controls.signals(level, anchor, owner).getFirst();
            assertReadOnly(helper, hold, "hold");
            helper.assertTrue(Ports.itemAt(level, anchor).isPresent(), "controller retains its item port");
            var inventory = level.getCapability(Capabilities.ItemHandler.BLOCK, anchor.block(level), null);
            inventory.insertItem(0, new ItemStack(Items.APPLE, 7), false);
            inventory.insertItem(inventory.getSlots() - 1, new ItemStack(Items.BREAD, 5), false);
            helper.assertTrue(hold.readings().get("items").read(level).orElseThrow().equals(Value.of(12)),
                "count includes both ends of the vault");
            helper.assertTrue(hold.readings().get("capacity").read(level).orElseThrow()
                .equals(Value.of(inventory.getSlots() * 64)), "capacity covers all slots");
        }).thenSucceed();
    }

    private static void assertReadOnly(GameTestHelper helper, Signal signal, String part) {
        helper.assertTrue(signal.part().equals(part) && signal.type().equals(SignalType.DATA) && !signal.direct()
            && signal.write(helper.getLevel(), null, Value.PULSE) == Signal.Write.REFUSED, part + " is read-only");
    }
}
