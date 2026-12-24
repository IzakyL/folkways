package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.look.MaidLooks;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import java.util.Optional;
import java.util.function.Predicate;
import software.bernie.geckolib.cache.GeckoLibCache;

// Passenger movement comes from the vehicle. Only vehicles that actually seat their riders
// should bend the resident's legs; standing passengers keep their ordinary pose.
final class ResidentAnimation {
    private ResidentAnimation() {
    }

    static boolean seated(ResidentEntity resident) {
        return resident.isPassenger() && resident.getVehicle() != null && resident.getVehicle().shouldRiderSit();
    }

    // Look only in this model's own baked file, not in another model's fallback animation file.
    static boolean hasMotion(ResidentLook.Model model, String name) {
        var file = GeckoLibCache.getBakedAnimations().get(model.animations());
        var clip = file == null ? null : file.getAnimation(name);
        if (clip == null) {
            return false;
        }
        for (var bone : clip.boneAnimations()) {
            for (var channel : java.util.List.of(bone.rotationKeyFrames(), bone.positionKeyFrames(), bone.scaleKeyFrames())) {
                if (!channel.xKeyframes().isEmpty() || !channel.yKeyframes().isEmpty() || !channel.zKeyframes().isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    static Optional<String> named(ResidentLook.Model model, String name) {
        String animation = MaidLooks.layerAnimation(model, name).orElse(name);
        return Optional.of(animation).filter(key -> hasMotion(model, key));
    }

    static Optional<String> leisure(ResidentEntity resident, ResidentLook.Model model) {
        return leisure(resident, model, name -> hasMotion(model, name));
    }

    static Optional<String> leisure(ResidentEntity resident, ResidentLook.Model model, Predicate<String> hasMotion) {
        String motion = resident.workMotion().id();
        String key = seated(resident) ? motion + "_seated" : motion;
        return Optional.ofNullable(model.leisureAnimations().get(key)).filter(hasMotion);
    }

    static Optional<String> work(ResidentEntity resident, ResidentLook.Model model) {
        ResidentMotion motion = resident.workMotion();
        if (motion == ResidentMotion.NONE || motion == ResidentMotion.SLEEPING || leisure(resident, model).isPresent()) {
            return Optional.empty();
        }
        if (seated(resident) && motion != ResidentMotion.DINING && motion != ResidentMotion.DRINKING
                && motion != ResidentMotion.RELAXING) {
            return Optional.empty();
        }
        if (motion == ResidentMotion.FISHING) {
            var fishing = named(model, "hold_mainhand:fishing");
            if (fishing.isPresent()) {
                return fishing;
            }
        }
        // A directed motion plays the clip for the way it reaches; a model that authors only the motion itself
        // plays that one whichever way.
        String clip = resident.workClip();
        return named(model, clip).or(() -> named(model, motion.id())).or(() -> named(model, "folkways." + clip));
    }

    // A resident sleeps in a vanilla bed, laid flat along it by the renderer. Touhou Little Maid's generic sleep
    // clips curl the body up and shift its root to suit the maid's bed, which leaves it hovering off-centre
    // over ours; a compatible rig therefore lies down with the supplement, any other rig with its own clip. A
    // clip the model authors for this motion itself still comes first.
    static Optional<String> sleep(ResidentLook.Model model) {
        String motion = ResidentMotion.SLEEPING.id();
        return named(model, motion).or(() -> named(model, "folkways." + motion)).or(() -> named(model, "sleep"));
    }

    static String loop(ResidentEntity resident, ResidentLook.Model model, boolean moving) {
        if (resident.isSleeping() || resident.workMotion() == ResidentMotion.SLEEPING) {
            return sleep(model).orElse(model.idleAnimation());
        }
        Optional<String> leisure = leisure(resident, model);
        if (leisure.isPresent()) {
            return leisure.get();
        }
        if (seated(resident)) {
            return model.seatedAnimation().orElse(model.idleAnimation());
        }
        if (resident.isPassenger()) {
            return model.idleAnimation();
        }
        // Remote entities may move by interpolation while their local velocity is zero. Vanilla
        // still updates the stride from displacement, so do not let GeckoLib keep them in idle.
        float stride = resident.walkAnimation.speed();
        if (moving || stride > 0.01F) {
            // A normal walk settles near 0.68; leave room for interpolation noise below a run.
            return (resident.isSprinting() || stride > 0.85F)
                ? named(model, "run").orElse(model.walkAnimation()) : model.walkAnimation();
        }
        return model.idleAnimation();
    }
}
