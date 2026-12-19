package io.github.izakyl.folkways.vanilla.person;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.object.DataTicket;

/**
 * Eases a resident's model from one motion into the next. GeckoLib cuts a layer off the moment it stops, and moves
 * into a new clip only linearly; here a layer that starts, changes or stops is cross-faded instead: the bones it drove
 * or now drives start from where they were last drawn and ease, over {@link #TICKS}, into the pose the layers now give
 * them. Whatever the layers do meanwhile carries on underneath, so a walk that resumes after work keeps its stride.
 */
@OnlyIn(Dist.CLIENT)
final class ResidentGeoBlend {
    /** How long a change of motion is eased over, in ticks; the seat lift follows the same curve. */
    static final float TICKS = 6;

    private static final DataTicket<ResidentGeoBlend> TICKET = new DataTicket<>("folkways_motion_blend", ResidentGeoBlend.class);

    // What each eased layer played when last drawn, and the bones it drove.
    private final Map<String, RawAnimation> playing = new HashMap<>();
    private final Map<String, Set<String>> driven = new HashMap<>();
    // Every bone's pose as last drawn: rotation, position, scale.
    private final Map<String, float[]> last = new HashMap<>();
    private Map<String, float[]> from = Map.of();
    private float since = Float.NaN;
    // The seat lift: where it eases from, where to, and since when.
    private boolean seated;
    private float liftFrom;
    private float liftTo;
    private float liftSince = Float.NaN;

    static ResidentGeoBlend of(AnimatableManager<?> manager) {
        ResidentGeoBlend blend = manager.getData(TICKET);
        if (blend == null) {
            blend = new ResidentGeoBlend();
            manager.setData(TICKET, blend);
        }
        return blend;
    }

    /** Smoothstep: no jolt as a change begins or as it settles. */
    static float ease(float progress) {
        float t = Mth.clamp(progress, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /**
     * Cross-fades the bones of every listed layer whose clip started, changed, restarted or stopped since the last
     * draw, and keeps easing any fade still under way.
     */
    void apply(AnimatableManager<?> manager, List<String> layers, Iterable<CoreGeoBone> bones, float now) {
        Set<String> changed = new HashSet<>();
        for (String name : layers) {
            AnimationController<?> layer = manager.getAnimationControllers().get(name);
            if (layer == null) {
                continue;
            }
            boolean stopped = layer.getAnimationState() == AnimationController.State.STOPPED;
            RawAnimation clip = stopped ? null : layer.getCurrentRawAnimation();
            boolean restarted = layer.getAnimationState() == AnimationController.State.TRANSITIONING;
            Set<String> bonesNow = clip == null || layer.getCurrentAnimation() == null ? Set.of()
                : boneNames(layer.getCurrentAnimation().animation().boneAnimations());
            if (restarted || clip != playing.get(name)) {
                changed.addAll(driven.getOrDefault(name, Set.of()));
                changed.addAll(bonesNow);
            }
            playing.put(name, clip);
            driven.put(name, bonesNow);
        }
        if (!changed.isEmpty() && !last.isEmpty()) {
            // A fade still under way keeps its bones, starting again from where they were last drawn.
            Map<String, float[]> start = new HashMap<>();
            if (fading(now)) {
                from.keySet().forEach(bone -> copy(bone, start));
            }
            changed.forEach(bone -> copy(bone, start));
            from = start;
            since = now;
        }
        float weight = fading(now) ? ease((now - since) / TICKS) : 1;
        for (CoreGeoBone bone : bones) {
            float[] pose = last.computeIfAbsent(bone.getName(), key -> new float[9]);
            float[] start = weight < 1 ? from.get(bone.getName()) : null;
            if (start != null) {
                bone.setRotX(Mth.lerp(weight, start[0], bone.getRotX()));
                bone.setRotY(Mth.lerp(weight, start[1], bone.getRotY()));
                bone.setRotZ(Mth.lerp(weight, start[2], bone.getRotZ()));
                bone.setPosX(Mth.lerp(weight, start[3], bone.getPosX()));
                bone.setPosY(Mth.lerp(weight, start[4], bone.getPosY()));
                bone.setPosZ(Mth.lerp(weight, start[5], bone.getPosZ()));
                bone.setScaleX(Mth.lerp(weight, start[6], bone.getScaleX()));
                bone.setScaleY(Mth.lerp(weight, start[7], bone.getScaleY()));
                bone.setScaleZ(Mth.lerp(weight, start[8], bone.getScaleZ()));
            }
            pose[0] = bone.getRotX();
            pose[1] = bone.getRotY();
            pose[2] = bone.getRotZ();
            pose[3] = bone.getPosX();
            pose[4] = bone.getPosY();
            pose[5] = bone.getPosZ();
            pose[6] = bone.getScaleX();
            pose[7] = bone.getScaleY();
            pose[8] = bone.getScaleZ();
        }
    }

    /**
     * How far the model is drawn above the resident while it eases into or out of a seat: {@code height} once seated,
     * nothing once standing, eased between over the same time as the seated clip blends in.
     */
    float lift(boolean seatedNow, float height, float now) {
        float target = seatedNow ? height : 0;
        if (seatedNow != seated || Float.isNaN(liftSince)) {
            // The first sight of a resident takes its seat as it is; a change eases from wherever the lift was.
            liftFrom = Float.isNaN(liftSince) ? target : liftAt(now);
            liftSince = now;
            seated = seatedNow;
        }
        liftTo = target;
        return liftAt(now);
    }

    private float liftAt(float now) {
        return Mth.lerp(ease((now - liftSince) / TICKS), liftFrom, liftTo);
    }

    private boolean fading(float now) {
        return !Float.isNaN(since) && now - since < TICKS && now >= since;
    }

    private void copy(String bone, Map<String, float[]> into) {
        float[] pose = last.get(bone);
        if (pose != null && !into.containsKey(bone)) {
            into.put(bone, Arrays.copyOf(pose, pose.length));
        }
    }

    private static Set<String> boneNames(BoneAnimation[] animations) {
        Set<String> names = new HashSet<>();
        for (BoneAnimation animation : animations) {
            names.add(animation.boneName());
        }
        return names;
    }
}
