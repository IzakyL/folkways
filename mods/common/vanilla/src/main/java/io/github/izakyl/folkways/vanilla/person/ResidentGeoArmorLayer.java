package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoParts.Part;
import java.util.EnumSet;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

// A replaced-entity animatable is not a LivingEntity, so GeckoLib's ItemArmorGeoLayer cannot read its
// slots. Read the real resident instead and retain the loader's generic model hook (used by straw hats).
final class ResidentGeoArmorLayer extends GeoRenderLayer<ResidentGeoBackend.Crew> {
    private final ResidentGeoBackend backend;
    private final HumanoidModel<ResidentEntity> inner;
    private final HumanoidModel<ResidentEntity> outer;
    private final ModelManager models;
    private final EnumSet<Part> drawn = EnumSet.noneOf(Part.class);

    ResidentGeoArmorLayer(ResidentGeoBackend backend, EntityRendererProvider.Context context) {
        super(backend);
        this.backend = backend;
        inner = new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR));
        outer = new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        models = context.getModelManager();
    }

    @Override
    public void preRender(PoseStack pose, ResidentGeoBackend.Crew crew, BakedGeoModel baked,
            RenderType renderType, MultiBufferSource buffers, VertexConsumer buffer, float partialTick,
            int light, int overlay) {
        drawn.clear();
    }

    @Override
    public void renderForBone(PoseStack pose, ResidentGeoBackend.Crew crew, GeoBone bone,
            RenderType renderType, MultiBufferSource buffers, VertexConsumer buffer, float partialTick,
            int light, int overlay) {
        ResidentEntity resident = backend.getCurrentEntity();
        Part part = Part.of(bone.getName());
        if (resident == null || part == null || bone.isHidden() || !drawn.add(part)) {
            return;
        }
        for (EquipmentSlot slot : part.slots) {
            ItemStack stack = resident.getItemBySlot(slot);
            if (!(stack.getItem() instanceof ArmorItem armor) || armor.getEquipmentSlot() != slot) {
                continue;
            }
            HumanoidModel<ResidentEntity> original = slot == EquipmentSlot.LEGS ? inner : outer;
            original.setAllVisible(false);
            ModelPart anchor = part.in(original);
            anchor.loadPose(anchor.getInitialPose());
            anchor.setPos(0.0F, 0.0F, 0.0F);
            anchor.setRotation(0.0F, 0.0F, 0.0F);
            anchor.visible = true;
            if (part == Part.HEAD) {
                original.hat.copyFrom(anchor);
                original.hat.visible = true;
            }
            original.young = resident.isBaby();
            original.crouching = resident.isCrouching();
            pose.pushPose();
            try {
                // The layer is already inside this bone's animated transform. Move to the humanoid part's
                // pivot and change from Gecko's upward Y axis to the humanoid model's downward Y axis once.
                // Bedrock bodies pivot at the waist, where a humanoid body hangs from the neck: use the top
                // centre of the torso's main cube there.
                GeoCube main = mainCube(bone);
                if (part == Part.BODY && main != null) {
                    float[] box = ResidentGeoParts.bounds(main);
                    pose.translate((box[0] + box[1]) / 2, box[3], (box[4] + box[5]) / 2);
                } else {
                    pose.translate(bone.getPivotX() / 16.0F, bone.getPivotY() / 16.0F, bone.getPivotZ() / 16.0F);
                }
                pose.scale(-1.0F, -1.0F, 1.0F);
                if (main != null) {
                    // The bone's main cube: YSM torsos list small trims before the body itself.
                    Vec3 size = main.size();
                    pose.scale(ResidentGeoParts.ratio(size.x, part.width), ResidentGeoParts.ratio(size.y, part.height), ResidentGeoParts.ratio(size.z, part.depth));
                }
                ResidentArmorRendering.draw(models, pose, buffers, resident, stack, armor, slot, original,
                    partialTick, light);
            } finally {
                pose.popPose();
            }
        }
        // Layer buffers can invalidate the bone renderer's active consumer.
        if (renderType != null) {
            buffers.getBuffer(renderType);
        }
    }

    static GeoCube mainCube(GeoBone bone) {
        return ResidentGeoParts.largest(bone.getCubes().stream());
    }
}
