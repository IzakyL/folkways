package io.github.izakyl.folkways.vanilla.person;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Poses a vanilla humanoid from the same key-posed clip a model look plays, so both looks share one source.
 *
 * <p>The clip is authored on a jointed rig (waist, chest, head, upper arm, forearm, hand, thigh, shin), while a
 * vanilla humanoid has one piece per limb and a torso hinged at the neck with head and arms as its siblings. So
 * the clip is played on a vanilla-sized copy of that rig (forward kinematics in vanilla model space, where
 * Bedrock rotation values apply unchanged and y points down) and each vanilla part is placed where its joint
 * ended up: torso, head and shoulders follow the bent waist and chest, each arm points from the shoulder to
 * where the clip's fist is and keeps the forearm and wrist twist about its length, and keyed legs point from the
 * hip toward the clip's ankle. Elbow and wrist bends cannot show on a single-piece arm; their effect survives
 * only as the arm's direction and twist, and a hand the clip brings in close, to the mouth or the chest, is
 * carried out in front of the body until a full arm's length reaches it. A single-piece leg cannot bend either:
 * while the hips are low, kneeling or sitting on the ground, a keyed leg lies along the clip's thigh, so a
 * kneeling thigh stands on the ground and a seated one stretches out ahead. Unkeyed legs keep the vanilla stride
 * or seated pose, and a resident seated on something keeps its seat's height. Tail and ear channels have no
 * vanilla part to land on and are left out.
 */
@OnlyIn(Dist.CLIENT)
final class ResidentSkinPose {
    // The reference rig's joints scaled to the vanilla body, measured from each part's pivot (y down).
    private static final float WAIST = 12.0F;
    private static final float CHEST = 7.7F;
    private static final float ELBOW = 4.0F;
    private static final float WRIST = 8.5F;
    private static final float FIST = 1.5F;
    private static final float KNEE = 4.9F;
    private static final float ANKLE = 10.4F;
    private static final float LEG = 12.0F;
    private static final float GROUND = 24.0F;
    // How far from the shoulder a vanilla arm shows its hand and what it holds.
    private static final float REACH = 9.0F;
    private static final float LOWER = 2.5F;
    // Reference-rig pixels to vanilla pixels, by leg length.
    private static final float SCALE = 12.0F / 19.0F;
    private static final Vector3f DOWN = new Vector3f(0, 1, 0);

    private ResidentSkinPose() {
    }

    static void apply(HumanoidModel<?> model, ResidentMotionClips.Clip clip, float seconds, boolean seated,
            boolean lying) {
        Vector3f value = new Vector3f();
        Vector3f lifted = seated ? value.zero() : clip.position(seconds, value).mul(SCALE);
        Vector3f shift = new Vector3f(lifted.x, -lifted.y, lifted.z);

        Matrix3f waist = rotation(clip, "UpBody", seconds, 0, 0);
        Matrix3f chest = new Matrix3f(waist).mul(rotation(clip, "UpperBody", seconds, 0, 0));
        Vector3f chestAt = new Vector3f(0, CHEST - WAIST, 0).mul(waist).add(0, WAIST, 0).add(shift);
        Vector3f neck = new Vector3f(0, -CHEST, 0).mul(chest).add(chestAt);

        place(model.body, neck, chest);
        // The look the vanilla model has just set joins the clip's head offset, as GeckoLib adds it to the bone.
        place(model.head, neck, new Matrix3f(chest).mul(rotation(clip, "Head", seconds, model.head.xRot, model.head.yRot)));
        arm(model.rightArm, clip, "Right", seconds, neck, chest);
        arm(model.leftArm, clip, "Left", seconds, neck, chest);
        if (!seated) {
            leg(model.rightLeg, clip, "Right", seconds, shift, lying);
            leg(model.leftLeg, clip, "Left", seconds, shift, lying);
        }
    }

    private static void arm(ModelPart arm, ResidentMotionClips.Clip clip, String side, float seconds, Vector3f neck,
            Matrix3f chest) {
        var rest = arm.getInitialPose();
        Vector3f shoulder = new Vector3f(rest.x, rest.y, rest.z).mul(chest).add(neck);
        Matrix3f upper = new Matrix3f(chest).mul(rotation(clip, side + "Arm", seconds, 0, 0));
        Vector3f twist = clip.rotation(side + "ForeArm", seconds, new Vector3f())
            .add(clip.rotation(side + "Hand", seconds, new Vector3f()));
        Matrix3f fore = new Matrix3f(upper).mul(rotation(clip, side + "ForeArm", seconds, 0, 0));
        Matrix3f hand = new Matrix3f(fore).mul(rotation(clip, side + "Hand", seconds, 0, 0));
        Vector3f fist = new Vector3f(0, ELBOW, 0).mul(upper)
            .add(new Vector3f(0, WRIST - ELBOW, 0).mul(fore))
            .add(new Vector3f(0, FIST, 0).mul(hand));
        float close = fist.length();
        if (close < REACH) {
            // Out along the chest's front until the hand is an arm's length away, and a little lower the closer it
            // was brought in, since what it holds stands up from the end of the arm: a cup comes to the lips.
            Vector3f ahead = new Vector3f(0, 0, -1).mul(chest);
            float along = fist.dot(ahead);
            fist.fma(-along + (float) Math.sqrt(along * along - close * close + REACH * REACH), ahead);
            fist.fma(LOWER * Math.min(1, (REACH - close) / 3), new Vector3f(DOWN).mul(chest));
        }
        Matrix3f folded = fold(upper, fist).mul(new Matrix3f().rotationY(twist.y * Mth.DEG_TO_RAD));
        place(arm, shoulder, folded);
    }

    private static void leg(ModelPart leg, ResidentMotionClips.Clip clip, String side, float seconds, Vector3f shift,
            boolean lying) {
        if (!clip.keys(side + "Leg")) {
            return;
        }
        var rest = leg.getInitialPose();
        Vector3f hip = new Vector3f(rest.x, rest.y, rest.z).add(shift);
        Matrix3f thigh = rotation(clip, side + "Leg", seconds, 0, 0);
        Matrix3f shin = new Matrix3f(thigh).mul(rotation(clip, side + "LowerLeg", seconds, 0, 0));
        Vector3f ankle = new Vector3f(0, KNEE, 0).mul(thigh).add(new Vector3f(0, ANKLE - KNEE, 0).mul(shin));
        if (!lying && GROUND - hip.y < LEG - 0.5F) {
            // Kneeling or sitting: the leg is the thigh, and whatever passes below the ground is hidden by it.
            ankle.set(0, LEG, 0).mul(thigh);
        }
        place(leg, hip, fold(thigh, ankle));
    }

    // The limb rotation turned, by the shortest way, so the piece points at the given end point.
    private static Matrix3f fold(Matrix3f limb, Vector3f end) {
        Vector3f along = new Vector3f(DOWN).mul(limb);
        if (end.lengthSquared() < 1.0E-6F) {
            return new Matrix3f(limb);
        }
        Quaternionf turn = new Quaternionf().rotationTo(along, new Vector3f(end).normalize());
        return new Matrix3f().set(turn).mul(limb);
    }

    private static Matrix3f rotation(ResidentMotionClips.Clip clip, String bone, float seconds, float pitch, float yaw) {
        Vector3f degrees = clip.rotation(bone, seconds, new Vector3f());
        return new Matrix3f().rotationZYX(degrees.z * Mth.DEG_TO_RAD, degrees.y * Mth.DEG_TO_RAD + yaw,
            degrees.x * Mth.DEG_TO_RAD + pitch);
    }

    private static void place(ModelPart part, Vector3f at, Matrix3f rotation) {
        Vector3f euler = rotation.getEulerAnglesZYX(new Vector3f());
        part.setPos(at.x, at.y, at.z);
        part.setRotation(euler.x, euler.y, euler.z);
    }
}
