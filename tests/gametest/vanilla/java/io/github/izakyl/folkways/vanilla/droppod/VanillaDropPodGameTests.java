package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.testing.Cleanup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class VanillaDropPodGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(VanillaDropPodGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 60)
    public static void crewPodLoadsAndLandsWithoutCreate(GameTestHelper helper) {
        // The regular vanilla profile also exercises Create railways; use vanilla-no-create for this case.
        if (ModList.get().isLoaded("create")) {
            helper.succeed();
            return;
        }
        helper.assertFalse(OptionalIntegrations.CREATE.enabled(), "Create is absent");
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 4, 2));
        var launcher = DropPodContent.LAUNCHER.get();
        var launcherItem = new ItemStack(DropPodContent.LAUNCHER_ITEM.get());
        var podItem = DropPodContent.stack(PodBlock.Kind.CREW, "");
        helper.assertFalse(podItem.isEmpty(), "crew pod is registered");
        helper.assertFalse(launcherItem.isEmpty(), "launcher is registered");

        level.setBlockAndUpdate(pos.below(2), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, launcher.defaultBlockState());
        launcher.setPlacedBy(level, pos, launcher.defaultBlockState(), null, launcherItem);
        var gate = (LauncherBlockEntity) level.getBlockEntity(pos);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, podItem);
        BlockPos top = pos.above();
        var hit = new BlockHitResult(Vec3.atCenterOf(top).add(0, .5, 0), Direction.UP, top, false);
        helper.assertTrue(podItem.getItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit))
            .consumesAction(), "crew pod loads by hand");
        helper.assertTrue(gate.loaded() && podItem.isEmpty(), "both halves loaded and item consumed");
        var pod = gate.pod().orElseThrow();
        Cleanup.on(helper, pod::discard);
        var estimate = gate.landing();

        level.setBlockAndUpdate(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        helper.succeedWhen(() -> {
            helper.assertFalse(gate.loaded(), "redstone fired the launcher");
            helper.assertTrue(pod.landed(), "crew pod landed");
            helper.assertTrue(pod.position().distanceTo(estimate) < 1.5, "estimate and landing agree");
        });
    }
    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 60)
    public static void supplyPodLoadsAndLandsWithoutCreate(GameTestHelper helper) {
        if (ModList.get().isLoaded("create")) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 5, 2));
        BlockPos landing = pos.below(2);
        level.setBlockAndUpdate(landing.below(), Blocks.STONE.defaultBlockState());
        var launcher = DropPodContent.LAUNCHER.get();
        level.setBlockAndUpdate(pos, launcher.defaultBlockState());
        launcher.setPlacedBy(level, pos, launcher.defaultBlockState(), null,
            new ItemStack(DropPodContent.LAUNCHER_ITEM.get()));
        var gate = (LauncherBlockEntity) level.getBlockEntity(pos);

        var item = DropPodContent.stack(PodBlock.Kind.SUPPLY, "");
        var contents = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
        contents.set(0, new ItemStack(net.minecraft.world.item.Items.BREAD, 12));
        contents.set(11, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 32));
        contents.set(26, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 5));
        item.set(net.minecraft.core.component.DataComponents.CONTAINER,
            net.minecraft.world.item.component.ItemContainerContents.fromItems(contents));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        BlockPos top = pos.above();
        var hit = new BlockHitResult(Vec3.atCenterOf(top).add(0, .5, 0), Direction.UP, top, false);
        helper.assertTrue(item.getItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit))
            .consumesAction(), "supply pod loads by hand");
        helper.assertTrue(gate.loaded() && item.isEmpty(), "both halves loaded and item consumed");

        level.setBlockAndUpdate(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        helper.succeedWhen(() -> {
            helper.assertFalse(gate.loaded(), "redstone fired the launcher");
            var state = level.getBlockState(landing);
            helper.assertTrue(state.getBlock() instanceof PodBlock pod && pod.kind() == PodBlock.Kind.SUPPLY
                && state.getValue(PodBlock.LANDED) && PodBlock.lower(state), "supply pod landed");
            helper.assertTrue(level.getBlockState(landing.above()).is(state.getBlock())
                && level.getBlockState(landing.above()).getValue(PodBlock.LANDED), "upper landed half");
            var handler = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                landing, Direction.NORTH);
            helper.assertTrue(handler != null && handler.getSlots() == 27, "27 accessible slots");
            for (int slot = 0; slot < 27; slot++) {
                helper.assertTrue(ItemStack.matches(contents.get(slot), handler.getStackInSlot(slot)),
                    "slot contents preserved: " + slot);
            }
        });
    }
}
