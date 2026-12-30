package io.github.izakyl.folkways.vanilla.droppod.create;

import io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity;
import io.github.izakyl.folkways.vanilla.droppod.PodBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

public final class PodLoading {
    private PodLoading() {
    }

    /** During the assembly scan a tube contributes its contents, not its casing. */
    public static BlockState contents(LevelAccessor level, BlockPos pos, BlockState original) {
        if (level.getBlockEntity(pos) instanceof LauncherBlockEntity tube) {
            return tube.contained() == null ? Blocks.AIR.defaultBlockState() : tube.contained().state();
        }
        return original;
    }

    public static boolean place(LevelAccessor level, BlockPos pos, BlockState state, StructureBlockInfo info) {
        return state.getBlock() instanceof PodBlock
            && level.getBlockEntity(pos) instanceof LauncherBlockEntity tube
            && tube.load(new StructureBlockInfo(pos, state, info.nbt()));
    }

    public static boolean remove(LevelAccessor level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof PodBlock && level.getBlockEntity(pos) instanceof LauncherBlockEntity tube
            && tube.contained() != null && tube.contained().state().is(state.getBlock())) {
            tube.clear();
            return true;
        }
        return false;
    }
}
