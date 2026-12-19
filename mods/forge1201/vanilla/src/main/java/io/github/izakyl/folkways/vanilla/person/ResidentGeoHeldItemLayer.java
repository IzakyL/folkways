package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Locale;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

@OnlyIn(Dist.CLIENT)
final class ResidentGeoHeldItemLayer extends GeoRenderLayer<ResidentGeoBackend.Crew> {

    private final ResidentGeoBackend backend;
    private final ItemInHandRenderer items;
    private final CastLineRenderer castLine;
    private boolean drawn;
    private GeoBone hand;
    private float gripOffset;
    // A carried dish: the other hand, and where each palm and the model's root were drawn this frame.
    private GeoBone otherHand;
    private float otherGripOffset;
    private Vector3f rightPalm;
    private Vector3f leftPalm;
    private Matrix4f root;
    private Matrix3f rootNormal;

    ResidentGeoHeldItemLayer(ResidentGeoBackend backend, EntityRendererProvider.Context context, CastLineRenderer castLine) {
        super(backend);
        this.backend = backend;
        this.castLine = castLine;
        items = context.getItemInHandRenderer();
    }

    @Override
    public void preRender(PoseStack pose, ResidentGeoBackend.Crew crew, BakedGeoModel baked, RenderType type,
        MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
        drawn = false;
        hand = null;
        otherHand = null;
        rightPalm = null;
        leftPalm = null;
        root = null;
        int other = Integer.MAX_VALUE;
        int best = Integer.MAX_VALUE;
        ResidentEntity body = backend.getCurrentEntity();
        boolean weapon = body != null && ResidentWeaponPoses.of(body).isPresent();
        for (var candidate : backend.getGeoModel().getAnimationProcessor().getRegisteredBones()) { if (!(candidate instanceof GeoBone bone)) continue;
            String name = bone.getName().replace("_", "").toLowerCase(Locale.ROOT);
            int rank = switch (name) {
                case "righthandlocator", "rightitem", "itemright" -> weapon ? 4 : 0;
                case "righthand", "handright" -> 1;
                case "rightforearm", "forearmright" -> 2;
                case "rightarm", "armright", "rarm" -> weapon ? 0 : 3;
                default -> Integer.MAX_VALUE;
            };
            if (!bone.isHidden() && rank < best) {
                hand = bone;
                best = rank;
                gripOffset = switch (name) {
                    case "rightarm", "armright", "rarm" -> 10;
                    case "rightforearm", "forearmright" -> 5;
                    default -> 0;
                };
            }
            int otherRank = switch (name) {
                case "lefthand", "handleft" -> 1;
                case "leftforearm", "forearmleft" -> 2;
                case "leftarm", "armleft", "larm" -> 3;
                default -> Integer.MAX_VALUE;
            };
            if (!bone.isHidden() && otherRank < other) {
                otherHand = bone;
                other = otherRank;
                otherGripOffset = otherRank == 3 ? 10 : otherRank == 2 ? 5 : 0;
            }
        }
    }

    // Both palms and the model's root are recorded as their bones are drawn; the dish is drawn after the model.
    private boolean carry(PoseStack pose, ResidentEntity body, GeoBone bone) {
        if (!CarriedDish.carried(body)) {
            return false;
        }
        // The first bone drawn is the model's root, hidden or not: its frame stands level with the body's facing.
        if (root == null) {
            root = new Matrix4f(pose.last().pose());
            rootNormal = new Matrix3f(pose.last().normal());
        }
        if (bone == hand) {
            rightPalm = palm(pose, bone, gripOffset);
        } else if (bone == otherHand) {
            leftPalm = palm(pose, bone, otherGripOffset);
        }
        return true;
    }

    // The dish is drawn once the whole model is, in the frame recorded while its bones were: not midway through
    // them, where its own buffer would cut the model's short.
    @Override
    public void render(PoseStack pose, ResidentGeoBackend.Crew crew, BakedGeoModel baked, RenderType type,
        MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
        ResidentEntity body = backend.getCurrentEntity();
        if (body == null || !CarriedDish.carried(body) || rightPalm == null || leftPalm == null || root == null) {
            return;
        }
        pose.pushPose();
        pose.last().pose().set(root).setTranslation(new Vector3f(rightPalm).add(leftPalm).mul(0.5F));
        pose.last().normal().set(rootNormal);
        CarriedDish.render(body, body.getMainHandItem(), pose, buffers, light);
        pose.popPose();
    }

    private static Vector3f palm(PoseStack pose, GeoBone bone, float offset) {
        return pose.last().pose().transformPosition(new Vector3f(bone.getPivotX(), bone.getPivotY() - offset - 2,
            bone.getPivotZ()).div(16));
    }

    @Override
    public void renderForBone(PoseStack pose, ResidentGeoBackend.Crew crew, GeoBone bone, RenderType type,
        MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
        ResidentEntity body = backend.getCurrentEntity();
        if (body != null && carry(pose, body, bone)) {
            return;
        }
        if (drawn
            || body == null
            || bone.isHidden()
            || body.getMainHandItem().isEmpty()
            || bone != hand) {
            return;
        }
        drawn = true;
        pose.pushPose();
        try {
            pose.translate(bone.getPivotX() / 16F, (bone.getPivotY() - gripOffset) / 16F, bone.getPivotZ() / 16F);
            pose.scale(-1, -1, 1);
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.mulPose(Axis.YP.rotationDegrees(180));
            castLine.rodTip(body, body.getMainHandItem(), ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, pose);
            items.renderItem(
                body,
                body.getMainHandItem(),
                ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                false,
                pose,
                buffers,
                light);
        } finally {
            pose.popPose();
        }
        if (type != null) {
            buffers.getBuffer(type);
        }
    }
}
