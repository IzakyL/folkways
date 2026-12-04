package io.github.izakyl.folkways.vanilla.droppod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;

/** Both cells are ordinary pushable blocks. The accompanying entity owns the payload and seat. */
public final class PodBlock extends Block {
    public enum Kind {
        CREW("crew_pod"), BOMBARD("bombard_shell"), EMPLACEMENT("emplacement_pod"), ARMORY("armory_pod");

        public final String id;

        Kind(String id) {
            this.id = id;
        }
    }

    private final Kind kind;

    public PodBlock(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
            .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
    }

    public Kind kind() {
        return kind;
    }

    public static boolean lower(BlockState state) {
        return state.getBlock() instanceof PodBlock
            && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
    }

    @Override
    public boolean isStickyBlock(BlockState state) {
        return true;
    }

    @Override
    public boolean canStickTo(BlockState state, BlockState other) {
        return other.is(this) && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)
            != other.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)
            && state.getValue(BlockStateProperties.HORIZONTAL_FACING) == other.getValue(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.DOUBLE_BLOCK_HALF);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos upper = context.getClickedPos().above();
        return upper.getY() < context.getLevel().getMaxBuildHeight()
            && context.getLevel().getBlockState(upper).canBeReplaced(context)
            ? defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,
                context.getHorizontalDirection().getOpposite()) : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        level.setBlock(pos.above(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 3);
        if (level instanceof ServerLevel server) {
            DropPodEntity pod = DropPodEntity.createDocked(server, pos, kind, stack.getOrDefault(DropPodContent.PAYLOAD.get(), ""));
            if (pod != null && placer != null) {
                io.github.izakyl.folkways.core.resident.api.Bodies.colonyOf(placer)
                    .or(() -> placer instanceof Player ? io.github.izakyl.folkways.core.colony.charter.Charters
                        .joined(server.getServer(), placer.getUUID()).stream().findFirst().map(c -> c.id())
                        : java.util.Optional.empty()).ifPresent(pod::owner);
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                BlockHitResult hit) {
        if (kind != Kind.CREW) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            BlockPos lower = lower(state) ? pos : pos.below();
            DropPodEntity.at(server, lower).ifPresent(pod -> {
                if (pod.getFirstPassenger() == player) pod.disembark();
                else player.startRiding(pod);
            });
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel server) {
            BlockPos lower = lower(state) ? pos : pos.below();
            DropPodEntity.at(server, lower).ifPresent(pod -> pod.unpack(player.isCreative()));
            BlockPos other = lower(state) ? pos.above() : pos.below();
            if (level.getBlockState(other).is(this)) level.setBlock(other, Blocks.AIR.defaultBlockState(), 3);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
