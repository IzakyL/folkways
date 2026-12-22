package io.github.izakyl.folkways.vanilla.shiproom;

import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.droppod.DropPodContent;
import io.github.izakyl.folkways.vanilla.droppod.DropPodLauncher;
import io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity;
import io.github.izakyl.folkways.vanilla.droppod.PodBlock;
import io.github.izakyl.folkways.vanilla.droppod.PodBlockEntity;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

final class PodReloadFixture {
    private PodReloadFixture() {
    }

    static void run(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(3, 4, 3));
        var first = tube(level, pos);
        var second = tube(level, pos.east(2));
        level.setBlockAndUpdate(pos.east(), Blocks.BARREL.defaultBlockState());
        var rack = (BarrelBlockEntity) level.getBlockEntity(pos.east());
        rack.setItem(0, DropPodContent.stack(PodBlock.Kind.CREW, ""));
        rack.setItem(1, DropPodContent.stack(PodBlock.Kind.CREW, ""));
        var supply = DropPodContent.stack(PodBlock.Kind.SUPPLY, "");
        supply.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.APPLE, 3))));
        rack.setItem(2, supply);

        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(first.loaded() && second.loaded(), "both tubes took a pod from the barrel");
        }).thenExecute(() -> {
            var crew = first.pod().orElseThrow();
            var neighbour = second.pod().orElseThrow();
            Cleanup.on(helper, crew::discard);
            Cleanup.on(helper, neighbour::discard);
            helper.assertTrue(crew.docked() && neighbour.docked() && !rack.getItem(2).isEmpty(),
                "each tube docked one crew seat");
            var owner = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "drop_pod_launcher");
            var fire = Controls.signals(level, WorldPos.of(level, pos), owner).getFirst();
            var operator = PersonBody.RESIDENT.get().create(level);
            operator.setPos(pos.south().getBottomCenter());
            helper.assertTrue(fire.write(level, null, Value.PULSE) == Signal.Write.REFUSED, "launcher needs an operator");
            helper.assertTrue(fire.part().equals("fire") && fire.write(level, operator, Value.PULSE) == Signal.Write.WRITTEN,
                "the first launcher accepts the operator's pulse");
            helper.assertTrue(!crew.docked() && !first.loaded() && neighbour.docked() && second.loaded(),
                "only the addressed tube launched");
        }).thenWaitUntil(() -> helper.assertTrue(first.loaded(), "the first tube reloaded")).thenExecute(() -> {
            var supplies = new SimpleContainer(27);
            PodBlockEntity.readItems(first.contained().nbt(), supplies, level.registryAccess());
            helper.assertTrue(rack.isEmpty() && supplies.countItem(Items.APPLE) == 3,
                "the reloaded supply pod kept its contents");
        }).thenSucceed();
    }

    private static LauncherBlockEntity tube(ServerLevel level, BlockPos pos) {
        var lower = DropPodContent.LAUNCHER.get().defaultBlockState();
        level.setBlockAndUpdate(pos, lower);
        level.setBlockAndUpdate(pos.above(), lower.setValue(DropPodLauncher.HALF, DoubleBlockHalf.UPPER));
        return (LauncherBlockEntity) level.getBlockEntity(pos);
    }
}
