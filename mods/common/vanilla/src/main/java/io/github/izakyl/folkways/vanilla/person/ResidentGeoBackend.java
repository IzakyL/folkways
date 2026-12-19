package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.look.MaidLooks;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import java.util.Optional;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.constant.DataTickets;

public final class ResidentGeoBackend extends ResidentGeoRenderer {

    private ResidentGeoBackend(EntityRendererProvider.Context context, CastLineRenderer castLine) {
        super(context, Crew.INSTANCE);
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
    void prepareModel() {
        ResidentLook.Model model = getCurrentEntity() == null ? null
            : ResidentRig.modelOf(getCurrentEntity()).orElse(null);
        withScale(model == null ? 1.0F : model.scale());
        // Resolve animation names against this resident's file, even when other models use the same names.
        ((ResidentRig) getGeoModel()).currentModel = model;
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
        float height = seated ? seatHeight(resident) : 0;
        var manager = Crew.INSTANCE.getAnimatableInstanceCache().getManagerForId(resident.getId());
        float lift = Crew.blend(manager).lift(seated, height, resident.tickCount + partialTick);
        return lift == 0 ? offset : offset.add(0, lift, 0);
    }

    public static final class Crew extends ResidentAnimator {
        static final Crew INSTANCE = new Crew();
        // After the first ticks, a short motion that already finished stays done.
        private static final int FRESH_SWING_TICKS = 1;

        private Crew() {
        }

        static Motion layer(String layer) {
            return state -> {
                if (!(state.getData(DataTickets.ENTITY) instanceof ResidentEntity resident)) {
                    return STOP;
                }
                return ResidentRig.modelOf(resident).flatMap(model -> MaidLooks.layerAnimation(model, layer)
                    .filter(name -> {
                        var file = GeckoLibCache.getBakedAnimations().get(model.animations());
                        return file != null && file.getAnimation(name) != null;
                    }))
                    .map(name -> state.setAndContinue(loop(name))).orElse(STOP);
            };
        }

        static final Motion MOVE = state -> {
            Entity entity = state.getData(DataTickets.ENTITY);
            if (!(entity instanceof ResidentEntity resident)) {
                return STOP;
            }
            return ResidentRig.modelOf(resident)
                .map(model -> state.setAndContinue(
                    loop(ResidentAnimation.loop(resident, model, state.isMoving()))))
                .orElse(STOP);
        };

        // A swing the server sends is one piece of work, so it plays the work motion through once: started
        // while the swing is fresh, and left to finish even after the shorter vanilla swing has ended.
        static final Motion WORK = state -> {
            Entity entity = state.getData(DataTickets.ENTITY);
            if (!(entity instanceof ResidentEntity resident)) {
                return STOP;
            }
            Optional<ResidentLook.Model> model = ResidentRig.modelOf(resident);
            var controller = state.getController();
            if (model.isEmpty() || resident.isSleeping()) {
                controller.forceAnimationReset();
                return STOP;
            }
            boolean fresh = resident.swinging && resident.swingTime <= FRESH_SWING_TICKS;
            if (resident.workMotion() == ResidentMotion.FISHING) {
                Optional<String> cast = ResidentAnimation.named(model.get(), "swing:fishing_rod");
                if (cast.isPresent()) {
                    var clip = once(cast.get());
                    if (fresh) {
                        controller.forceAnimationReset();
                        return state.setAndContinue(clip);
                    }
                    // Finish an authored cast before settling into the held rod loop.
                    if (clip.equals(controller.getCurrentRawAnimation()) && !controller.hasAnimationFinished()) {
                        return CONTINUE;
                    }
                }
            }
            Optional<String> motion = ResidentAnimation.work(resident, model.get());
            if (motion.isPresent()) {
                return state.setAndContinue(loop(motion.get()));
            }
            if (ResidentAnimation.seated(resident) || ResidentAnimation.leisure(resident, model.get()).isPresent()) {
                controller.forceAnimationReset();
                return STOP;
            }
            Optional<String> work = model.get().workAnimation();
            if (work.isEmpty()) {
                return STOP;
            }
            var clip = once(work.get());
            boolean playing = clip.equals(controller.getCurrentRawAnimation()) && !controller.hasAnimationFinished();
            if (!playing && fresh) {
                controller.forceAnimationReset();
                return state.setAndContinue(clip);
            }
            return playing ? CONTINUE : STOP;
        };

        @Override
        public EntityType<?> getReplacingEntityType() {
            return PersonBody.RESIDENT.get();
        }
    }
}
