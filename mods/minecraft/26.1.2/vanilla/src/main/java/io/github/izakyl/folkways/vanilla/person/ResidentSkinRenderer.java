package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.izakyl.folkways.core.equipment.api.WornGearLayers;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

final class ResidentSkinRenderer extends HumanoidMobRenderer<ResidentEntity, AvatarRenderState, PlayerModel> {
    private static final class State extends AvatarRenderState {
        Identifier texture;
        ResidentMotionClips.Clip clip;
        ResidentWeaponPoses.Pose weapon;
        CarriedDish dish;
        boolean casting;
        boolean fishingSwing;
        boolean sleeping;
    }

    ResidentSkinRenderer(EntityRendererProvider.Context context, CastLineRenderer castLine, boolean slim) {
        super(context, new LeisureModel(context.bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim), 0.5F);
        addLayer(ResidentArmorRendering.layer(this, context, slim));
        layers.removeIf(layer -> layer.getClass() == ItemInHandLayer.class);
        addLayer(new ItemInHandLayer<AvatarRenderState, PlayerModel>(this) {
            @Override
            protected void submitArmWithItem(AvatarRenderState avatar, ItemStackRenderState item, ItemStack stack,
                    HumanoidArm arm, PoseStack pose, SubmitNodeCollector collector, int light) {
                State state = (State) avatar;
                if (state.dish != null) {
                    if (arm == state.mainArm) {
                        carry(state, pose, collector, light);
                    }
                } else if (state.casting && arm == state.mainArm) {
                    pose.pushPose();
                    getParentModel().translateToHand(state, arm, pose);
                    pose.mulPose(Axis.XP.rotationDegrees(-90));
                    pose.mulPose(Axis.YP.rotationDegrees(180));
                    pose.translate((arm == HumanoidArm.LEFT ? -1 : 1) / 16F, 0.125F, -0.625F);
                    castLine.rodTip(item, pose);
                    item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
                    pose.popPose();
                } else {
                    super.submitArmWithItem(avatar, item, stack, arm, pose, collector, light);
                }
            }
        });
        WornGearLayers.of(this, context).forEach(this::addLayer);
    }

    private void carry(State state, PoseStack pose, SubmitNodeCollector collector, int light) {
        Vector3f right = palm(getModel().rightArm);
        Vector3f left = palm(getModel().leftArm);
        pose.pushPose();
        pose.translate((right.x + left.x) / 2, (right.y + left.y) / 2, (right.z + left.z) / 2);
        pose.mulPose(Axis.XP.rotationDegrees(180));
        state.dish.submit(pose, collector, light, state.outlineColor);
        pose.popPose();
    }

    private static Vector3f palm(ModelPart arm) {
        PoseStack at = new PoseStack();
        arm.translateAndRotate(at);
        return at.last().pose().transformPosition(new Vector3f(0, 10.0F / 16.0F, -1.0F / 16.0F));
    }

    @Override
    public AvatarRenderState createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(ResidentEntity resident, AvatarRenderState avatar, float partialTick) {
        super.extractRenderState(resident, avatar, partialTick);
        State state = (State) avatar;
        state.id = resident.getId();
        state.texture = ResidentLooks.of(resident).appearance().skin().texture();
        state.showHat = state.showJacket = state.showLeftSleeve = state.showRightSleeve = true;
        state.showLeftPants = state.showRightPants = true;
        state.isCrouching = false;
        state.isPassenger = ResidentAnimation.seated(resident);
        state.sleeping = resident.isSleeping();
        state.clip = ResidentMotionClips.of(resident.workClip()).orElse(null);
        state.weapon = ResidentWeaponPoses.of(resident).orElse(null);
        state.fishingSwing = resident.workMotion() == ResidentMotion.FISHING && resident.swinging;
        state.casting = CastLineRenderer.casting(resident, resident.getMainHandItem());
        state.dish = CarriedDish.extract(resident);
    }

    @Override
    public Identifier getTextureLocation(AvatarRenderState avatar) {
        return ((State) avatar).texture;
    }

    @Override
    protected ArmPose getArmPose(ResidentEntity resident, HumanoidArm arm) {
        InteractionHand hand = resident.getMainArm() == arm ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack stack = resident.getItemInHand(hand);
        if (stack.isEmpty()) {
            return ArmPose.EMPTY;
        }
        if (resident.isUsingItem() && resident.getUsedItemHand() == hand) {
            return switch (stack.getUseAnimation()) {
                case BLOCK -> ArmPose.BLOCK;
                case BOW -> ArmPose.BOW_AND_ARROW;
                case TRIDENT -> ArmPose.THROW_TRIDENT;
                case SPEAR -> ArmPose.SPEAR;
                case CROSSBOW -> ArmPose.CROSSBOW_CHARGE;
                default -> ArmPose.ITEM;
            };
        }
        return stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack) && !resident.swinging
            ? ArmPose.CROSSBOW_HOLD : ArmPose.ITEM;
    }

    private static final class LeisureModel extends PlayerModel {
        LeisureModel(ModelPart root, boolean slim) {
            super(root, slim);
        }

        @Override
        public void setupAnim(AvatarRenderState avatar) {
            super.setupAnim(avatar);
            State state = (State) avatar;
            if (state.clip != null) {
                float seconds = (state.ageInTicks + (state.id & 63) * 1.37F) / 20.0F;
                ResidentSkinPose.apply(this, state.clip, seconds, state.isPassenger, state.sleeping);
            }
            if (state.fishingSwing) {
                rightArm.xRot -= Mth.sin(state.attackTime * Mth.PI) * 0.9F;
            }
            if (state.weapon != null) {
                var right = state.weapon.right();
                var left = state.weapon.left();
                rightArm.setRotation(right.pitch(), right.yaw(), right.roll());
                leftArm.setRotation(left.pitch(), left.yaw(), left.roll());
            }
        }
    }
}
