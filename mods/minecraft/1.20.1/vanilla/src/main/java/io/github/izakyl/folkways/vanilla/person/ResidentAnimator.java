package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import io.github.izakyl.folkways.vanilla.person.look.MaidLooks;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.DataTicket;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

abstract class ResidentAnimator implements GeoReplacedEntity {
    static final AnimationController.State STOPPED = AnimationController.State.STOPPED;
    static final AnimationController.State TRANSITIONING = AnimationController.State.TRANSITIONING;
    static final PlayState STOP = PlayState.STOP;
    static final PlayState CONTINUE = PlayState.CONTINUE;

    @FunctionalInterface
    interface Motion extends AnimationController.AnimationStateHandler<Crew> {
    }

    private static final Map<String, RawAnimation> LOOPS = new ConcurrentHashMap<>();
    private static final Map<String, RawAnimation> ONCE = new ConcurrentHashMap<>();

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        Crew crew = (Crew) this;
        layers(controllers, crew, "pre_parallel");
        // ResidentGeoBlend eases every change of either layer, stopping included.
        controllers.add(new AnimationController<>(crew, "move", 0, Crew.MOVE));
        controllers.add(new AnimationController<>(crew, "work", 0, Crew.WORK));
        layers(controllers, crew, "parallel");
    }

    private static void layers(AnimatableManager.ControllerRegistrar controllers, Crew crew, String prefix) {
        for (int index = 0; index < MaidLooks.PARALLEL_LAYERS; index++) {
            String layer = prefix + index;
            controllers.add(new AnimationController<>(crew, layer, 0, Crew.layer(layer)));
        }
    }

    static RawAnimation loop(String name) {
        return LOOPS.computeIfAbsent(name, key -> RawAnimation.begin().thenLoop(key));
    }

    static RawAnimation once(String name) {
        return ONCE.computeIfAbsent(name, key -> RawAnimation.begin().thenPlay(key));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    private static final DataTicket<ResidentGeoBlend> TICKET = new DataTicket<>("folkways_motion_blend", ResidentGeoBlend.class);

    static ResidentGeoBlend blend(AnimatableManager<?> manager) {
        ResidentGeoBlend blend = manager.getData(TICKET);
        if (blend == null) {
            blend = new ResidentGeoBlend();
            manager.setData(TICKET, blend);
        }
        return blend;
    }
}
