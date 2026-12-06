package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.build.api.ShipDiagnostics;
import io.github.izakyl.folkways.core.facility.api.linkage.RedstonePulseReceiver;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class DropPodLauncher extends Block implements EntityBlock, RedstonePulseReceiver, ShipDiagnostics {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    private static final VoxelShape TUBE = Shapes.or(box(0, 0, 0, 2, 16, 16),
        box(14, 0, 0, 16, 16, 16), box(2, 0, 0, 14, 16, 2), box(2, 0, 14, 14, 16, 16));

    public static boolean lower(BlockState state) {
        return state.getBlock() instanceof DropPodLauncher && state.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    public DropPodLauncher(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
            .setValue(HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos upper = context.getClickedPos().above();
        return upper.getY() < context.getLevel().getMaxBuildHeight()
            && context.getLevel().getBlockState(upper).canBeReplaced(context)
            ? defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()) : null;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), 3);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockPos other = lower(state) ? pos.above() : pos.below();
        if (!level.isClientSide() && level.getBlockState(other).is(this)) {
            level.setBlock(other, Blocks.AIR.defaultBlockState(), 3);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TUBE;
    }

    @Override
    public BlockPos pulsePosition(BlockState state, BlockPos cell) {
        return lower(state) ? cell : cell.below();
    }

    @Override
    public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return true;
    }

    @Override
    public List<String> shipWarnings(ServerLevel level, BlockPos position) {
        if (!lower(level.getBlockState(position))) return List.of();
        List<String> warnings = new ArrayList<>();
        BlockPos below = position.below();
        if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
            warnings.add("folkways.drop_pod.blocked_below");
        }
        for (int i = 2; i <= 3; i++) {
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
        return (world, at, block, entity) -> {
            if (entity instanceof LauncherBlockEntity launcher) launcher.tick();
        };
    }
}
