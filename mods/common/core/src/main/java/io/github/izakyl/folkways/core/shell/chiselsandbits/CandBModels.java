package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.front.api.StructureModels;
import java.util.LinkedHashMap;
import mod.chiselsandbits.block.ChiseledBlock;
import mod.chiselsandbits.client.model.baked.chiseled.ChiselRenderType;
import mod.chiselsandbits.client.model.baked.chiseled.ChiseledBlockBakedModelManager;
import mod.chiselsandbits.client.model.baked.simple.CombinedModel;
import mod.chiselsandbits.client.util.BlockInformationUtils;
import mod.chiselsandbits.utils.MultiStateSnapshotUtils;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

final class CandBModels {
    private CandBModels() {
    }

    static void setup() {
        BuiltInRegistries.BLOCK.forEach(CandBModels::register);
    }

    static void register(Block block) {
        if (!(block instanceof ChiseledBlock)) {
            return;
        }
        StructureModels.register(block, (view, ghost) -> {
            var decoded = CandBStructureCodec.validated(ghost.payload().tag());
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
            return models;
        });
    }
}
