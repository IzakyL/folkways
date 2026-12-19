package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.izakyl.folkways.core.equipment.api.WornGearLayers;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

@OnlyIn(Dist.CLIENT)
public final class ResidentSkinRenderer extends HumanoidMobRenderer<ResidentEntity, PlayerModel<ResidentEntity>> {
    private final PlayerModel<ResidentEntity> wide;
    private final PlayerModel<ResidentEntity> slim;

    public ResidentSkinRenderer(EntityRendererProvider.Context context, CastLineRenderer castLine) {
        super(context, new LeisureModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.wide = this.model;
        this.slim = new LeisureModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        addLayer(new HumanoidArmorLayer<>(this,
            new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
            new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
        // The held item is drawn by the layer below, which knows a cast rod and a carried dish: not twice.
        layers.removeIf(layer -> layer.getClass() == ItemInHandLayer.class);
        addLayer(new ItemInHandLayer<ResidentEntity, PlayerModel<ResidentEntity>>(this, context.getItemInHandRenderer()) {
            @Override
            protected void renderArmWithItem(LivingEntity entity, ItemStack stack, ItemDisplayContext display,
                    HumanoidArm arm, PoseStack pose, MultiBufferSource buffers, int light) {
                if (entity instanceof ResidentEntity resident && CarriedDish.carried(resident)) {
                    if (stack == resident.getMainHandItem()) {
                        carry(resident, stack, pose, buffers, light);
                    }
                } else if (entity instanceof ResidentEntity resident && CastLineRenderer.casting(resident, stack)) {
                    pose.pushPose();
                    getParentModel().translateToHand(arm, pose);
                    pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
                    pose.mulPose(Axis.YP.rotationDegrees(180.0F));
                    boolean left = arm == HumanoidArm.LEFT;
                    pose.translate((left ? -1 : 1) / 16.0F, 0.125F, -0.625F);
                    castLine.rodTip(resident, stack, display, left, pose);
                    context.getItemInHandRenderer().renderItem(resident, stack, display, left, pose, buffers, light);
                    pose.popPose();
                } else {
                    super.renderArmWithItem(entity, stack, display, arm, pose, buffers, light);
                }
            }
        });
        WornGearLayers.of(this).forEach(this::addLayer);
    }

    // The dish rests between both hands, level whatever the arms do: model space has y down and the face toward -z.
    private void carry(ResidentEntity resident, ItemStack dish, PoseStack pose, MultiBufferSource buffers, int light) {
        Vector3f right = palm(getModel().rightArm);
        Vector3f left = palm(getModel().leftArm);
        pose.pushPose();
        pose.translate((right.x + left.x) / 2, (right.y + left.y) / 2, (right.z + left.z) / 2);
        pose.mulPose(Axis.XP.rotationDegrees(180.0F));
        CarriedDish.render(resident, dish, pose, buffers, light);
        pose.popPose();
    }

    private static Vector3f palm(ModelPart arm) {
        PoseStack at = new PoseStack();
        arm.translateAndRotate(at);
        return at.last().pose().transformPosition(new Vector3f(0, 10.0F / 16.0F, -1.0F / 16.0F));
    }

    @Override
    public void render(ResidentEntity resident, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light) {
        this.model = skinOf(resident).arms() == ResidentLook.Arms.SLIM ? slim : wide;
        super.render(resident, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(ResidentEntity resident) {
        return skinOf(resident).texture();
    }

    private static ResidentLook.Skin skinOf(ResidentEntity resident) {
        return ResidentLooks.of(resident).appearance().skin();
    }
    private static final class LeisureModel extends PlayerModel<ResidentEntity> {
        LeisureModel(ModelPart root, boolean slim) { super(root, slim); }

        private static ArmPose heldPose(ResidentEntity resident, InteractionHand hand) {
            ItemStack stack = resident.getItemInHand(hand);
            if (stack.isEmpty()) {
                return ArmPose.EMPTY;
            }
            if (resident.isUsingItem() && resident.getUsedItemHand() == hand) {
                return switch (stack.getUseAnimation()) {
                    case BLOCK -> ArmPose.BLOCK;
                    case BOW -> ArmPose.BOW_AND_ARROW;
                    case SPEAR -> ArmPose.THROW_SPEAR;
                    case CROSSBOW -> ArmPose.CROSSBOW_CHARGE;
                    default -> ArmPose.ITEM;
                };
            }
            return stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack) && !resident.swinging
                ? ArmPose.CROSSBOW_HOLD : ArmPose.ITEM;
        }

        @Override
        public void setupAnim(ResidentEntity resident, float stride, float amount, float age, float yaw, float pitch) {
            // The model is shared by every skin resident: start each from the rest layout, since a work pose
            // moves the parts' pivots as well as turning them.
            for (ModelPart part : java.util.List.of(head, body, rightArm, leftArm, rightLeg, leftLeg)) {
                part.resetPose();
            }
            crouching = false;
            rightArmPose = resident.getMainArm() == HumanoidArm.RIGHT
                ? heldPose(resident, InteractionHand.MAIN_HAND) : heldPose(resident, InteractionHand.OFF_HAND);
            leftArmPose = resident.getMainArm() == HumanoidArm.LEFT
                ? heldPose(resident, InteractionHand.MAIN_HAND) : heldPose(resident, InteractionHand.OFF_HAND);
            super.setupAnim(resident, stride, amount, age, yaw, pitch);
            // The activity plays the same Blender clip a model look plays. Vanilla keeps the stride and seated
            // legs unless the clip poses them, and a stable offset keeps neighbours at one station out of step.
            ResidentMotion motion = resident.workMotion();
            float seconds = (age + (resident.getId() & 63) * 1.37F) / 20.0F;
            ResidentMotionClips.of(resident.workClip()).ifPresent(clip -> ResidentSkinPose.apply(this, clip, seconds,
                ResidentAnimation.seated(resident), resident.isSleeping()));
            if (motion == ResidentMotion.FISHING && resident.swinging) {
                rightArm.xRot -= Mth.sin(attackTime * Mth.PI) * 0.9F;
            }
            ResidentWeaponPoses.of(resident)
                .ifPresent(
                pose -> {
                    rightArm.setRotation(pose.right().pitch(), pose.right().yaw(), pose.right().roll());
                    leftArm.setRotation(pose.left().pitch(), pose.left().yaw(), pose.left().roll());
                });
            hat.copyFrom(head); jacket.copyFrom(body);
            rightSleeve.copyFrom(rightArm); leftSleeve.copyFrom(leftArm);
            rightPants.copyFrom(rightLeg); leftPants.copyFrom(leftLeg);
        }
    }

}
