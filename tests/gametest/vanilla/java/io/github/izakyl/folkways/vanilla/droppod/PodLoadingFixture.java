package io.github.izakyl.folkways.vanilla.droppod;

import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

final class PodLoadingFixture {
    private PodLoadingFixture() {
    }

    static void run(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(3, 3, 3));
        var first = tube(level, pos);
        var second = tube(level, pos.east(2));
        level.setBlockAndUpdate(pos.east(), Blocks.BARREL.defaultBlockState());
        var rack = (BarrelBlockEntity) level.getBlockEntity(pos.east());
        rack.setItem(0, DropPodContent.stack(PodBlock.Kind.CREW, ""));
        var supply = DropPodContent.stack(PodBlock.Kind.SUPPLY, "");
        supply.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.APPLE, 3))));
        rack.setItem(1, supply);

        helper.startSequence().thenIdle(60).thenExecute(() -> {
            helper.assertTrue(first.contained() == null && second.contained() == null
                && !rack.getItem(0).isEmpty() && !rack.getItem(1).isEmpty(), "neither tube pulls pods from storage");
            push(level, pos, rack.removeItem(0, 1));
            push(level, pos.east(2), rack.removeItem(1, 1));
        }).thenWaitUntil(() -> {
            helper.assertTrue(first.loaded() && second.loaded(), "both pistons pushed their pods into the tubes");
        }).thenExecute(() -> {
            var crew = first.pod().orElseThrow();
            Cleanup.on(helper, crew::discard);
            var supplies = new SimpleContainer(27);
            PodBlockEntity.readItems(second.contained().nbt(), supplies, level.registryAccess());
            helper.assertTrue(crew.docked() && supplies.countItem(Items.APPLE) == 3, "the seat and supplies survived loading");
            var owner = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "drop_pod_launcher");
            var fire = Controls.signals(level, WorldPos.of(level, pos), owner).getFirst();
            var operator = PersonBody.RESIDENT.get().create(level);
            operator.setPos(pos.south().getBottomCenter());
            helper.assertTrue(fire.write(level, null, Value.PULSE) == Signal.Write.REFUSED, "launcher needs an operator");
            helper.assertTrue(fire.part().equals("fire") && fire.write(level, operator, Value.PULSE) == Signal.Write.WRITTEN,
                "the first launcher accepts the operator's pulse");
            helper.assertTrue(!crew.docked() && !first.loaded() && second.loaded(), "only the addressed tube launched");
            rack.setItem(0, DropPodContent.stack(PodBlock.Kind.CREW, ""));
        }).thenIdle(60).thenExecute(() -> {
            helper.assertTrue(first.contained() == null && !rack.getItem(0).isEmpty(), "firing does not refill the tube");
        }).thenSucceed();
    }

    private static BlockState create(String name) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", name)).defaultBlockState();
    }

    private static void push(ServerLevel level, BlockPos pos, ItemStack stack) {
        var pod = ((BlockItem) stack.getItem()).getBlock();
        level.setBlockAndUpdate(pos.above(2), pod.defaultBlockState());
        pod.setPlacedBy(level, pos.above(2), pod.defaultBlockState(), null, stack);
        BlockPos piston = pos.above(4);
        level.setBlockAndUpdate(piston, create("mechanical_piston")
            .setValue(BlockStateProperties.FACING, Direction.DOWN)
            .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        for (int i = 1; i <= 2; i++) {
            level.setBlockAndUpdate(piston.above(i), create("piston_extension_pole")
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        }
        level.setBlockAndUpdate(piston.west(), create("creative_motor")
            .setValue(BlockStateProperties.FACING, Direction.EAST));
    }

    private static LauncherBlockEntity tube(ServerLevel level, BlockPos pos) {
        var lower = DropPodContent.LAUNCHER.get().defaultBlockState();
        level.setBlockAndUpdate(pos, lower);
        level.setBlockAndUpdate(pos.above(), lower.setValue(DropPodLauncher.HALF, DoubleBlockHalf.UPPER));
        return (LauncherBlockEntity) level.getBlockEntity(pos);
    }
}
