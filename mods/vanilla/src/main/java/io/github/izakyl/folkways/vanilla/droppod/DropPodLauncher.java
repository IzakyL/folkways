package io.github.izakyl.folkways.vanilla.droppod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

public final class DropPodLauncher extends Block implements EntityBlock, io.github.izakyl.folkways.core.facility.api.linkage.RedstonePulseReceiver,
        io.github.izakyl.folkways.core.build.draft.ShipDiagnostics {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public DropPodLauncher(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public boolean canConnectRedstone(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, Direction side) {
        return true;
    }

    @Override
    public java.util.List<String> shipWarnings(net.minecraft.server.level.ServerLevel level, BlockPos position) {
        java.util.List<String> warnings = new java.util.ArrayList<>();
        BlockPos below = position.below();
        if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
            warnings.add("folkways.drop_pod.blocked_below");
        }
        for (int i = 1; i <= 2; i++) {
            BlockPos at = position.above(i);
            BlockState state = level.getBlockState(at);
            if (!(state.getBlock() instanceof PodBlock) && !state.getCollisionShape(level, at).isEmpty()) {
                warnings.add("folkways.drop_pod.blocked_above");
                break;
            }
        }
        return warnings;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LauncherBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return (world, at, block, entity) -> {
            if (entity instanceof LauncherBlockEntity launcher) launcher.tick();
        };
    }
}
