package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.work.api.StructureCompat;
import io.github.izakyl.folkways.core.work.api.Voxelizer;
import io.github.izakyl.folkways.core.world.api.StructurePayload;
import mod.chiselsandbits.api.chiseling.eligibility.IEligibilityManager;
import mod.chiselsandbits.api.config.IServerConfiguration;
import mod.chiselsandbits.registrars.ModBlocks;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;

final class CandBVoxelizer implements Voxelizer {

    @Override
    public StructureCompat.Processing drawing() {
        return VoxelProcessing.drawing();
    }

    @Override
    public int resolution() {
        return IServerConfiguration.getInstance().getBitSize().get().getBitsPerBlockSide();
    }

    @Override
    public boolean supports(BlockState material) {
        var info = CandBMaterials.information(material);
        return IEligibilityManager.getInstance().canBeChiseled(info)
            && material.getFluidState().isEmpty()
            && material.getBlock().asItem() instanceof BlockItem;
    }

    @Override
    public BlockState carrier() {
        return ModBlocks.CHISELED_BLOCK.get().defaultBlockState();
    }

    @Override
    public StructurePayload encode(BlockState[] materials) {
        int size = resolution();
        if (materials.length != size * size * size) {
            throw StructureCompat.invalid();
        }
        var storage = CandBStructureCodec.empty(size);
        var palette = CandBMaterials.palette();
        try (var batch = storage.batch()) {
            for (int x = 0; x < size; x++) {
                if (Thread.currentThread().isInterrupted()) {
                    throw StructureCompat.invalid();
                }
                for (int y = 0; y < size; y++) {
                    for (int z = 0; z < size; z++) {
                        BlockState material = materials[(x * size + y) * size + z];
                        if (material != null) {
                            storage.setBlockInformation(x, y, z, palette.computeIfAbsent(material,
                                CandBMaterials::information));
                        }
                    }
                }
            }
        }
        try {
            StructurePayload payload = StructureCompat.tagged(carrier(), CandBStructureCodec.encode(storage));
            StructureCompat.inspect(carrier(), payload);
            return payload;
        } catch (StructureCompat.Failure failed) {
            throw failed;
        } catch (RuntimeException failed) {
            throw StructureCompat.invalid();
        }
    }
}
