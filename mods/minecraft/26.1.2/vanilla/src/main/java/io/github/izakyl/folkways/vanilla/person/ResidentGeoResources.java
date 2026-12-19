package io.github.izakyl.folkways.vanilla.person;

import com.geckolib.cache.GeckoLibResources;
import com.geckolib.renderer.base.GeoRenderState;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import net.minecraft.resources.Identifier;

abstract class ResidentGeoResources extends ResidentGeoModel {
    ResidentLook.Model currentModel;

    static Identifier key(Identifier file) {
        return GeckoLibResources.stripPrefixAndSuffix(file);
    }

    @Override
    public Identifier getModelResource(GeoRenderState state) {
        return key(((ResidentGeoRenderer.State) state).appearance.geometry());
    }

    @Override
    public Identifier getTextureResource(GeoRenderState state) {
        return ((ResidentGeoRenderer.State) state).appearance.texture();
    }

    @Override
    public Identifier getAnimationResource(Crew crew) {
        return key((currentModel == null ? ResidentRig.firstModelInPool() : currentModel).animations());
    }

    @Override
    public Identifier[] getAnimationResourceFallbacks(Crew crew) {
        return ResidentRig.loadedModels().stream().map(ResidentLook.Model::animations)
            .map(ResidentGeoResources::key).distinct().toArray(Identifier[]::new);
    }
}
