package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

abstract class ResidentGeoResources extends ResidentGeoModel {
    ResidentLook.Model currentModel;

    @Override
    public ResourceLocation getModelResource(Crew crew) {
        return ResidentRig.firstModelInPool().geometry();
    }

    @Override
    public ResourceLocation getTextureResource(Crew crew) {
        return ResidentRig.firstModelInPool().texture();
    }

    @Override
    public ResourceLocation getAnimationResource(Crew crew) {
        return (currentModel == null ? ResidentRig.firstModelInPool() : currentModel).animations();
    }

    @Override
    public ResourceLocation[] getAnimationResourceFallbacks(Crew crew) {
        return ResidentRig.loadedModels().stream()
            .map(ResidentLook.Model::animations)
            .distinct()
            .toArray(ResourceLocation[]::new);
    }

    @Override
    public ResourceLocation getModelResource(Crew crew, GeoRenderer<Crew> renderer) {
        return forCurrentEntity(renderer, ResidentLook.Model::geometry);
    }

    @Override
    public ResourceLocation getTextureResource(Crew crew, GeoRenderer<Crew> renderer) {
        return forCurrentEntity(renderer, ResidentLook.Model::texture);
    }

    private static ResourceLocation forCurrentEntity(
            GeoRenderer<Crew> renderer, Function<ResidentLook.Model, ResourceLocation> field) {
        Entity current = renderer instanceof GeoReplacedEntityRenderer<?, ?> replaced
            ? replaced.getCurrentEntity()
            : null;
        ResidentLook.Model model = current instanceof ResidentEntity resident
            ? ResidentRig.modelOf(resident).orElseGet(ResidentRig::firstModelInPool)
            : ResidentRig.firstModelInPool();
        return field.apply(model);
    }
}
