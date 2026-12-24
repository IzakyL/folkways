package io.github.izakyl.folkways.core.shell.cbc;

import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import io.github.izakyl.folkways.vanilla.droppod.DropPodContent;
import io.github.izakyl.folkways.vanilla.droppod.DropPodLauncher;
import io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity;
import io.github.izakyl.folkways.vanilla.droppod.PodBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class DropPodCbcGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DropPodCbcGameTests.class);
    }

    private static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
    }

    private static LauncherBlockEntity tube(ServerLevel level, BlockPos pos) {
        var state = DropPodContent.LAUNCHER.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        level.setBlockAndUpdate(pos.above(), state.setValue(DropPodLauncher.HALF, DoubleBlockHalf.UPPER));
        var stack = DropPodContent.stack(PodBlock.Kind.CREW, "");
        var pod = (PodBlock) ((BlockItem) stack.getItem()).getBlock();
        level.setBlockAndUpdate(pos.above(2), pod.defaultBlockState());
        pod.setPlacedBy(level, pos.above(2), pod.defaultBlockState(), null, stack);
        return (LauncherBlockEntity) level.getBlockEntity(pos);
    }

    private static void actuator(ServerLevel level, BlockPos pos, boolean cannonLoader) {
        level.setBlockAndUpdate(pos, block(cannonLoader ? "createbigcannons:cannon_loader" : "create:mechanical_piston")
            .setValue(BlockStateProperties.FACING, Direction.DOWN)
            .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        for (int i = 1; i <= 2; i++) {
            level.setBlockAndUpdate(pos.above(i), block("create:piston_extension_pole")
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        }
        if (cannonLoader) {
            level.setBlockAndUpdate(pos.below(), block("createbigcannons:ram_head")
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        }
        level.setBlockAndUpdate(pos.west(), block("create:creative_motor")
            .setValue(BlockStateProperties.FACING, Direction.EAST));
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void onlyPistonsLoadPodsWhileCbcLoadsCannons(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos first = helper.absolutePos(new BlockPos(3, 2, 3));
        BlockPos second = first.east(4);
        BlockPos cannon = first.south(4);
        var create = tube(level, first);
        var cbc = tube(level, second);
        actuator(level, first.above(4), false);
        actuator(level, second.above(5), true);

        for (int i = 0; i < 2; i++) {
            level.setBlockAndUpdate(cannon.above(i), block("createbigcannons:cast_iron_cannon_barrel")
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        }
        level.setBlockAndUpdate(cannon.above(2), block("createbigcannons:solid_shot")
            .setValue(BlockStateProperties.FACING, Direction.DOWN));
        level.setBlockAndUpdate(cannon.above(3), block("createbigcannons:powder_charge")
            .setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        actuator(level, cannon.above(5), true);
        helper.succeedWhen(() -> {
            helper.assertTrue(create.loaded(), "Create piston loaded the Folkways tube with CBC installed");
            helper.assertTrue(!cbc.loaded(), "CBC loader cannot insert pods into a launch tube");
            var bottom = (BigCannonBehavior) ((IBigCannonBlockEntity) level.getBlockEntity(cannon)).cannonBehavior();
            var top = (BigCannonBehavior) ((IBigCannonBlockEntity) level.getBlockEntity(cannon.above())).cannonBehavior();
            helper.assertTrue(bottom.block().state().is(block("createbigcannons:solid_shot").getBlock()),
                "CBC cannon received the shot");
            helper.assertTrue(top.block().state().is(block("createbigcannons:powder_charge").getBlock()),
                "CBC cannon received the charge");
        });
    }
}
