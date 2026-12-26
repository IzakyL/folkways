package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.front.api.Shape;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

public final class Housing {

    private Housing() {
    }

    static Shape bedShape() {
        // Beds without a block entity keep their membership in the colony ledger at the same foot cell.
        return EntityBlock.class.isAssignableFrom(BedBlock.class)
            ? new Shape.Block(Housing::isBed, Housing::sleepingCell)
            : new Shape.Point((level, pos) -> isBed(level.getBlockState(pos)), Housing::sleepingCell);
    }

    static boolean isBed(BlockState state) {
        return state.getBlock() instanceof BedBlock;
    }

    // A marked bed is kept at its foot and outlined with its pillow.
    public static Optional<BlockPos> pillow(BlockGetter level, BlockPos pos, BlockState state) {
        if (!isBed(state) || state.getValue(BedBlock.PART) != BedPart.FOOT) {
            return Optional.empty();
        }
        BlockPos head = pos.relative(BedBlock.getConnectedDirection(state));
        if (level instanceof Level world && !world.isLoaded(head)) {
            return Optional.empty();
        }
        return isBed(level.getBlockState(head)) ? Optional.of(head) : Optional.empty();
    }

    static BlockPos sleepingCell(BlockGetter level, BlockPos pos) {
        if (level instanceof Level world && !world.isLoaded(pos)) {
            return pos;
        }
        BlockState state = level.getBlockState(pos);
        if (isBed(state) && state.getValue(BedBlock.PART) == BedPart.HEAD) {
            return pos.relative(state.getValue(BedBlock.FACING).getOpposite());
        }
        return pos;
    }
}
