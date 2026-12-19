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
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

final class CandBModels {
    private CandBModels() {
    }

    static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> BuiltInRegistries.BLOCK.stream().filter(block -> block instanceof ChiseledBlock)
            .forEach(block -> StructureModels.register(block, (view, ghost) -> {
                var decoded = CandBStructureCodec.validated(ghost.payload().tag());
                var storage = decoded.storage();
                var counts = decoded.counts();
                var primary = counts.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).orElseThrow().getKey();
                var snapshot = MultiStateSnapshotUtils.createFromStorage(storage);
                var models = new LinkedHashMap<RenderType, BakedModel>();
                var manager = ChiseledBlockBakedModelManager.getInstance();
                for (RenderType layer : BlockInformationUtils.extractRenderTypes(counts.keySet())) {
                    models.put(layer, new CombinedModel(
                        manager.get(snapshot, (mod.chiselsandbits.blockinformation.BlockInformation) primary, ChiselRenderType.fromLayer(layer, false), layer),
                        manager.get(snapshot, (mod.chiselsandbits.blockinformation.BlockInformation) primary, ChiselRenderType.fromLayer(layer, true), layer)));
                }
                return models;
            })));
    }
}
