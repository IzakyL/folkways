package io.github.izakyl.folkways.vanilla.droppod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Two ordinary cells, with any persistent seat identity or inventory on the lower half. */
public class PodBlock extends Block implements net.minecraft.world.level.block.EntityBlock {
    public enum Kind {
        CREW("crew_pod"), EMPLACEMENT("emplacement_pod"), SUPPLY("supply_pod");

        public final String id;

        Kind(String id) {
            this.id = id;
        }
    }

    public static final BooleanProperty LANDED =
        BooleanProperty.create("landed");

    static final class Supply extends PodBlock {
        Supply(Properties properties) {
            super(Kind.SUPPLY, properties);
            registerDefaultState(defaultBlockState().setValue(LANDED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(LANDED);
        }
    }

    private final Kind kind;

    public PodBlock(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
            .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PodBlockEntity(pos, state);
    }

    public Kind kind() {
        return kind;
    }

    public static boolean lower(BlockState state) {
        return state.getBlock() instanceof PodBlock
            && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
    }

    @Override
    protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,
            net.minecraft.world.level.BlockGetter level, BlockPos pos,
            net.minecraft.world.phys.shapes.CollisionContext context) {
        if (kind != Kind.CREW) return box(2, 0, 2, 14, lower(state) ? 16 : 14, 14);
        boolean lower = lower(state);
        int bottom = lower ? 1 : 0;
        int top = lower ? 16 : 11;
        VoxelShape cabin = lower ? box(2, 0, 2, 14, 1, 14) : box(2, 11, 2, 14, 14, 14);
        Direction front = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        if (front != Direction.WEST) cabin = Shapes.or(cabin, box(2, bottom, 2, 3, top, 14));
        if (front != Direction.EAST) cabin = Shapes.or(cabin, box(13, bottom, 2, 14, top, 14));
        if (front != Direction.NORTH) cabin = Shapes.or(cabin, box(2, bottom, 2, 14, top, 3));
        if (front != Direction.SOUTH) cabin = Shapes.or(cabin, box(2, bottom, 13, 14, top, 14));
        return cabin;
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
        if (kind == Kind.SUPPLY) {
            // Supply pods are ordinary containers until the gate creates their flying entity.
            if (level.getBlockEntity(pos) instanceof PodBlockEntity data) data.restore(stack);
            return;
        }
        if (level instanceof ServerLevel server) {
            DropPodEntity pod = DropPodEntity.createDocked(server, pos, kind, stack.getOrDefault(DropPodContent.PAYLOAD.get(), ""));
            if (pod != null && level.getBlockEntity(pos) instanceof PodBlockEntity data) data.bind(pod);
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
        if (kind == Kind.SUPPLY) {
            BlockPos lower = lower(state) ? pos : pos.below();
            if (level instanceof ServerLevel && level.getBlockEntity(lower) instanceof PodBlockEntity data) {
                player.openMenu(new SimpleMenuProvider(
                    (id, inventory, viewer) -> ChestMenu.threeRows(id, inventory, data.inventory()),
                    getName()));
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }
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
            if (kind == Kind.SUPPLY) {
                if (!player.isCreative() && level.getBlockEntity(lower) instanceof PodBlockEntity data) {
                    popResource(level, lower, data.supplyStack());
                }
            } else {
                DropPodEntity.at(server, lower).ifPresent(pod -> pod.unpack(player.isCreative()));
            }
            BlockPos other = lower(state) ? pos.above() : pos.below();
            if (level.getBlockState(other).is(this)) level.setBlock(other, Blocks.AIR.defaultBlockState(), 3);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
