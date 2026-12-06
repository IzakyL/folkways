package io.github.izakyl.folkways.core.shell.create.actuator;

import com.simibubi.create.content.contraptions.gantry.GantryCarriageBlock;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.gantry.GantryShaftBlock;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.control.ControlRef;
import io.github.izakyl.folkways.core.facility.api.control.Motion;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class ActuatorFixture {
    private ActuatorFixture() {
    }

    public static void gantry(ServerLevel level, BlockPos start, Direction axis, BlockPos input) {
        for (int i = 0; i < 7; i++) {
            level.setBlockAndUpdate(start.relative(axis, i), create("gantry_shaft")
                .setValue(GantryShaftBlock.FACING, axis).setValue(GantryShaftBlock.PART, i == 0
                    ? GantryShaftBlock.Part.START : i == 6 ? GantryShaftBlock.Part.END : GantryShaftBlock.Part.MIDDLE));
        }
        BlockState carriage = create("gantry_carriage").setValue(GantryCarriageBlock.FACING, Direction.UP);
        if (GantryCarriageBlock.getValidGantryShaftAxis(carriage) != axis.getAxis()) {
            carriage = carriage.cycle(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        }
        level.setBlockAndUpdate(start.above(), carriage);
        if (input != null) {
            lever(level, input);
        }
        var clutch = start.relative(axis, 8);
        level.setBlockAndUpdate(clutch, create("clutch").setValue(BlockStateProperties.AXIS, axis.getAxis())
            .setValue(BlockStateProperties.POWERED, level.hasNeighborSignal(clutch)));
        level.setBlockAndUpdate(start.relative(axis, 7), create("shaft")
            .setValue(BlockStateProperties.AXIS, axis.getAxis()));
        level.setBlockAndUpdate(start.relative(axis, 9), create("creative_motor")
            .setValue(BlockStateProperties.FACING, axis.getOpposite()));
    }

    static void lever(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR)
            .setValue(LeverBlock.POWERED, true));
    }

    public static Motion sensor(ServerLevel level, BlockPos at) {
        return (Motion) Controls.resolve(level, new ControlRef(WorldPos.of(level, at), "motion")).orElseThrow();
    }

    static BlockState create(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:" + id)).defaultBlockState();
    }
}
