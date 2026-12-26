package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

abstract class ResidentGeoRenderer extends GeoReplacedEntityRenderer<ResidentEntity, Crew> {
    ResidentGeoRenderer(EntityRendererProvider.Context context, Crew crew) {
        super(context, new ResidentRig(), crew);
    }

    static float seatHeight(ResidentEntity resident) {
        return (float) resident.getVehicleAttachmentPoint(resident.getVehicle()).y;
    }

    abstract void prepareModel(ResidentEntity resident);

    @Override
    public net.minecraft.world.phys.Vec3 getRenderOffset(ResidentEntity resident, float partialTick) {
        return ResidentGeoBackend.seatOffset(super.getRenderOffset(resident, partialTick), resident, partialTick);
    }

    @Override
    public void preRender(PoseStack pose, Crew crew, BakedGeoModel baked, MultiBufferSource buffers,
            VertexConsumer buffer, boolean isReRender, float partialTick, int light, int overlay, int colour) {
        prepareModel(getCurrentEntity());
        super.preRender(pose, crew, baked, buffers, buffer, isReRender, partialTick, light, overlay, colour);
    }
}
