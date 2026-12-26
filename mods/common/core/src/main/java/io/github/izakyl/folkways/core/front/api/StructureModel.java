package io.github.izakyl.folkways.core.front.api;

import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;

public record StructureModel(Map<RenderType, BakedModel> layers) {
}
