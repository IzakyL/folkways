package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.front.api.StructureModel;
import java.util.LinkedHashMap;
import mod.chiselsandbits.client.model.baked.chiseled.ChiselRenderType;
import mod.chiselsandbits.client.model.baked.chiseled.ChiseledBlockBakedModelManager;
import mod.chiselsandbits.client.model.baked.simple.CombinedModel;
import mod.chiselsandbits.client.util.BlockInformationUtils;
import mod.chiselsandbits.utils.MultiStateSnapshotUtils;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;

final class CandBModel {
    private CandBModel() {
    }

    static StructureModel build(BlockAndTintGetter view, BlockPos pos, CandBStructureCodec.Validated decoded) {
        var storage = decoded.storage();
        var counts = decoded.counts();
        var primary = CandBMaterials.primary(counts);
        var snapshot = MultiStateSnapshotUtils.createFromStorage(storage);
        var models = new LinkedHashMap<RenderType, BakedModel>();
        var manager = ChiseledBlockBakedModelManager.getInstance();
        for (RenderType layer : BlockInformationUtils.extractRenderTypes(counts.keySet())) {
            models.put(layer, new CombinedModel(
                manager.get(snapshot, primary, ChiselRenderType.fromLayer(layer, false), layer),
                manager.get(snapshot, primary, ChiselRenderType.fromLayer(layer, true), layer)));
        }
        return new StructureModel(models);
    }
}
