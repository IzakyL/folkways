package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.front.api.StructureModel;
import mod.chiselsandbits.api.multistate.accessor.ISingleBlockAxisAlignedAreaAccessor;
import mod.chiselsandbits.api.neighborhood.IBlockNeighborhood;
import mod.chiselsandbits.client.model.block.ChiseledBlockStateModelManager;
import mod.chiselsandbits.utils.MultiStateSnapshotUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;

final class CandBModel {
    private CandBModel() {
    }

    static StructureModel build(BlockAndTintGetter view, BlockPos pos, CandBStructureCodec.Validated decoded) {
        var snapshot = MultiStateSnapshotUtils.createFromStorage(decoded.storage());
        if (!(snapshot instanceof ISingleBlockAxisAlignedAreaAccessor block)) {
            throw new IllegalArgumentException("A chiseled ghost must occupy one block");
        }
        var model = ChiseledBlockStateModelManager.getInstance().get(view, pos, block, IBlockNeighborhood.EMPTY);
        return new StructureModel(java.util.List.copyOf(model.parts()));
    }
}
