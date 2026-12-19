package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.vanilla.person.look.MaidLooks;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.util.GeckoLibUtil;

@OnlyIn(Dist.CLIENT)
public final class ResidentGeoBackend extends GeoReplacedEntityRenderer<ResidentEntity, ResidentGeoBackend.Crew> {

    private ResidentGeoBackend(EntityRendererProvider.Context context, CastLineRenderer castLine) {
        super(context, new ResidentRig(), Crew.INSTANCE);
        addRenderLayer(new ResidentGeoArmorLayer(this, context));
        addRenderLayer(new ResidentGeoHeldItemLayer(this, context, castLine));
        gear = new ResidentGeoGearLayer(this, context);
        addRenderLayer(gear);
    }

    private final ResidentGeoGearLayer gear;

    // The humanoid pose a worn-gear renderer follows while this backend draws the resident.
    static net.minecraft.client.model.HumanoidModel<ResidentEntity> gearModel(EntityRenderer<ResidentEntity> backend) {
        return ((ResidentGeoBackend) backend).gear.model();
    }

    public static EntityRenderer<ResidentEntity> create(EntityRendererProvider.Context context, CastLineRenderer castLine) {
        return new ResidentGeoBackend(context, castLine);
    }

    @Override
    public ResourceLocation getTextureLocation(ResidentEntity resident) {
        ResidentLook.Appearance appearance = ResidentLooks.of(resident).appearance();
        return appearance instanceof ResidentLook.Model model ? model.texture() : appearance.skin().texture();
    }

    // A model whose files have not reached GeckoLib (still on their way from the server, or not to be had on
    // this client) cannot be drawn; its resident wears the fallback skin meanwhile.
    static boolean loaded(ResidentLook.Model model) {
        return GeckoLibCache.getBakedModels().containsKey(model.geometry())
            && GeckoLibCache.getBakedAnimations().containsKey(model.animations());
    }

    @Override
    public void preRender(PoseStack pose, Crew crew, BakedGeoModel baked, MultiBufferSource buffers,
            VertexConsumer buffer, boolean isReRender, float partialTick, int light, int overlay, float r, float g, float b, float a) {
        withScale(getCurrentEntity() == null ? 1.0F
            : ResidentRig.modelOf(getCurrentEntity()).map(ResidentLook.Model::scale).orElse(1.0F));
        // Animation names such as YSM ride are shared by different models. Resolve them in this
        // resident's file first, rather than borrowing the first model in the pool's skeleton.
        ((ResidentRig) getGeoModel()).currentModel = getCurrentEntity() == null ? null
            : ResidentRig.modelOf(getCurrentEntity()).orElse(null);
        super.preRender(pose, crew, baked, buffers, buffer, isReRender, partialTick, light, overlay, r, g, b, a);
    }

    // A model whose seated clip is authored for a rider resting where the seat holds its passenger is drawn that much
    // above the resident, which rides like a player a vehicle attachment lower; it rises as the clip blends in.
    @Override
    public Vec3 getRenderOffset(ResidentEntity resident, float partialTick) {
        Vec3 offset = super.getRenderOffset(resident, partialTick);
        Optional<ResidentLook.Model> model = ResidentRig.modelOf(resident);
        if (model.isEmpty() || !MaidLooks.seatsAtPassengerPoint(model.get())) {
            return offset;
        }
        boolean seated = ResidentAnimation.seated(resident) && !resident.isSleeping();
        float height = seated ? (float) -resident.getMyRidingOffset() : 0;
        float lift = Crew.blend(resident).lift(seated, height, resident.tickCount + partialTick);
        return lift == 0 ? offset : offset.add(0, lift, 0);
    }

    public static final class Crew implements GeoReplacedEntity {
        static final Crew INSTANCE = new Crew();

        private static final Map<String, RawAnimation> LOOPS = new ConcurrentHashMap<>();
        private static final Map<String, RawAnimation> ONCE = new ConcurrentHashMap<>();
        // A swing's first ticks; later in the same swing a short work motion that already finished stays done.
        private static final int FRESH_SWING_TICKS = 1;

        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

        private Crew() {
        }

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            layers(controllers, "pre_parallel");
            // Neither layer transitions by itself: ResidentGeoBlend eases every change of either, stopping included.
            controllers.add(new AnimationController<>(this, "move", 0, Crew::chooseLoop));
            controllers.add(new AnimationController<>(this, "work", 0, Crew::chooseWork));
            layers(controllers, "parallel");
        }

        private void layers(AnimatableManager.ControllerRegistrar controllers, String prefix) {
            for (int index = 0; index < MaidLooks.PARALLEL_LAYERS; index++) {
                String layer = prefix + index;
                controllers.add(new AnimationController<>(this, layer, 0, state -> {
                    if (!(state.getData(DataTickets.ENTITY) instanceof ResidentEntity resident)) {
                        return PlayState.STOP;
                    }
                    return ResidentRig.modelOf(resident).flatMap(model -> MaidLooks.layerAnimation(model, layer)
                        .filter(name -> {
                            var file = GeckoLibCache.getBakedAnimations().get(model.animations());
                            return file != null && file.getAnimation(name) != null;
                        }))
                        .map(name -> state.setAndContinue(loop(name))).orElse(PlayState.STOP);
                }));
            }
        }

        private static PlayState chooseLoop(AnimationState<Crew> state) {
            Entity entity = state.getData(DataTickets.ENTITY);
            if (!(entity instanceof ResidentEntity resident)) {
                return PlayState.STOP;
            }
            return ResidentRig.modelOf(resident)
                .map(model -> state.setAndContinue(
                    loop(ResidentAnimation.loop(resident, model, state.isMoving()))))
                .orElse(PlayState.STOP);
        }

        // A swing the server sends is one piece of work, so it plays the work motion through once: started
        // while the swing is fresh, and left to finish even after the shorter vanilla swing has ended.
        private static PlayState chooseWork(AnimationState<Crew> state) {
            Entity entity = state.getData(DataTickets.ENTITY);
            if (!(entity instanceof ResidentEntity resident)) {
                return PlayState.STOP;
            }
            Optional<ResidentLook.Model> model = ResidentRig.modelOf(resident);
            AnimationController<Crew> controller = state.getController();
            if (model.isEmpty() || resident.isSleeping()) {
                controller.forceAnimationReset();
                return PlayState.STOP;
            }
            if (resident.workMotion() == ResidentMotion.FISHING && resident.swinging
                    && resident.swingTime <= FRESH_SWING_TICKS) {
                Optional<String> cast = ResidentAnimation.named(model.get(), "swing:fishing_rod");
                if (cast.isPresent()) {
                    controller.forceAnimationReset();
                    return state.setAndContinue(once(cast.get()));
                }
            }
            // Finish an authored cast before settling into the held rod loop.
            Optional<String> cast = ResidentAnimation.named(model.get(), "swing:fishing_rod");
            if (resident.workMotion() == ResidentMotion.FISHING && cast.isPresent()
                    && once(cast.get()).equals(controller.getCurrentRawAnimation()) && !controller.hasAnimationFinished()) {
                return PlayState.CONTINUE;
            }
            Optional<String> motion = ResidentAnimation.work(resident, model.get());
            if (motion.isPresent()) {
                return state.setAndContinue(loop(motion.get()));
            }
            if (ResidentAnimation.seated(resident) || ResidentAnimation.leisure(resident, model.get()).isPresent()) {
                controller.forceAnimationReset();
                return PlayState.STOP;
            }
            Optional<String> work = model.get().workAnimation();
            if (work.isEmpty()) {
                return PlayState.STOP;
            }
            boolean playing = once(work.get()).equals(controller.getCurrentRawAnimation()) && !controller.hasAnimationFinished();
            if (!playing && resident.swinging && resident.swingTime <= FRESH_SWING_TICKS) {
                controller.forceAnimationReset();
                return state.setAndContinue(once(work.get()));
            }
            return playing ? PlayState.CONTINUE : PlayState.STOP;
        }

        private static RawAnimation loop(String name) {
            return LOOPS.computeIfAbsent(name, key -> RawAnimation.begin().thenLoop(key));
        }

        private static RawAnimation once(String name) {
            return ONCE.computeIfAbsent(name, key -> RawAnimation.begin().thenPlay(key));
        }

        @Override
        public AnimatableInstanceCache getAnimatableInstanceCache() {
            return cache;
        }

        static ResidentGeoBlend blend(ResidentEntity resident) {
            return ResidentGeoBlend.of(INSTANCE.cache.getManagerForId(resident.getId()));
        }

        @Override
        public EntityType<?> getReplacingEntityType() {
            return PersonBody.RESIDENT.get();
        }
    }
}
