package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.vanilla.person.look.MaidLooks;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import io.github.izakyl.folkways.vanilla.person.look.ResidentMolang;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.molang.MolangParser;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.util.GeckoLibUtil;

@OnlyIn(Dist.CLIENT)
public final class ResidentGeoBackend extends GeoReplacedEntityRenderer<ResidentEntity, ResidentGeoBackend.Crew> {

    private ResidentGeoBackend(EntityRendererProvider.Context context, CastLineRenderer castLine) {
        super(context, new Rig(), Crew.INSTANCE);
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
            : modelOf(getCurrentEntity()).map(ResidentLook.Model::scale).orElse(1.0F));
        // Animation names such as YSM ride are shared by different models. Resolve them in this
        // resident's file first, rather than borrowing the first model in the pool's skeleton.
        ((Rig) getGeoModel()).currentModel = getCurrentEntity() == null ? null
            : modelOf(getCurrentEntity()).orElse(null);
        super.preRender(pose, crew, baked, buffers, buffer, isReRender, partialTick, light, overlay, r, g, b, a);
    }

    // A model whose seated clip is authored for a rider resting where the seat holds its passenger is drawn that much
    // above the resident, which rides like a player a vehicle attachment lower; it rises as the clip blends in.
    @Override
    public Vec3 getRenderOffset(ResidentEntity resident, float partialTick) {
        Vec3 offset = super.getRenderOffset(resident, partialTick);
        Optional<ResidentLook.Model> model = modelOf(resident);
        if (model.isEmpty() || !MaidLooks.seatsAtPassengerPoint(model.get())) {
            return offset;
        }
        boolean seated = ResidentAnimation.seated(resident) && !resident.isSleeping();
        float height = seated ? (float) -resident.getMyRidingOffset() : 0;
        float lift = Crew.blend(resident).lift(seated, height, resident.tickCount + partialTick);
        return lift == 0 ? offset : offset.add(0, lift, 0);
    }

    private static List<ResidentLook.Model> loadedModels() {
        return ResidentLooks.modelsInPool(Minecraft.getInstance().level).stream()
            .filter(ResidentGeoBackend::loaded)
            .toList();
    }

    private static Optional<ResidentLook.Model> modelOf(ResidentEntity resident) {
        return ResidentLooks.of(resident).appearance() instanceof ResidentLook.Model model
            ? Optional.of(model)
            : Optional.empty();
    }

    private static ResidentLook.Model firstModelInPool() {
        List<ResidentLook.Model> models = loadedModels();
        if (models.isEmpty()) {
            throw new IllegalStateException(
                "the pool has no model entry, so nothing dispatches to ResidentGeoBackend");
        }
        return models.get(0);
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
                    return modelOf(resident).flatMap(model -> MaidLooks.layerAnimation(model, layer)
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
            return modelOf(resident)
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
            Optional<ResidentLook.Model> model = modelOf(resident);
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

    private static final class Rig extends ResidentGeoModel {

        private static final String HEAD_BONE = "head";
        private static final List<String> BLENDED = List.of("move", "work");
        private ResidentLook.Model currentModel;

        @Override
        public void applyMolangQueries(AnimationState<Crew> state, double animTime) {
            if (!(state.getData(DataTickets.ENTITY) instanceof ResidentEntity resident)) {
                return;
            }
            EntityModelData head = state.getData(DataTickets.ENTITY_MODEL_DATA);
            for (ResidentMolang query : ResidentMolang.values()) {
                double value = query.value(resident, head == null ? 0 : head.headPitch(),
                    head == null ? 0 : head.netHeadYaw(), animTime, state.getPartialTick());
                MolangParser.INSTANCE.setValue(query.variable(), () -> value);
            }
            // TLM's bone_rot is a live struct: a later helper bone can read rotations applied earlier in
            // this animation pass. Resolve lazily, and return zero when another model lacks that bone.
            ResidentMolang.boneRotations().forEach((variable, query) -> MolangParser.INSTANCE.setValue(variable,
                () -> getBone(query.bone()).map(bone -> switch (query.axis()) {
                    case "x" -> -Math.toDegrees(bone.getRotX());
                    case "y" -> -Math.toDegrees(bone.getRotY());
                    default -> Math.toDegrees(bone.getRotZ());
                }).orElse(0.0)));
        }

        @Override
        public ResourceLocation getModelResource(Crew crew) {
            return firstModelInPool().geometry();
        }

        @Override
        public ResourceLocation getTextureResource(Crew crew) {
            return firstModelInPool().texture();
        }

        @Override
        public ResourceLocation getAnimationResource(Crew crew) {
            return (currentModel == null ? firstModelInPool() : currentModel).animations();
        }

        @Override
        public ResourceLocation[] getAnimationResourceFallbacks(Crew crew) {
            return loadedModels().stream()
                .map(ResidentLook.Model::animations)
                .distinct()
                .toArray(ResourceLocation[]::new);
        }

        @Override
        public void setCustomAnimations(Crew crew, long instanceId, AnimationState<Crew> state) {
            super.setCustomAnimations(crew, instanceId, state);
            Entity entity = state.getData(DataTickets.ENTITY);
            if (entity != null) {
                var manager = crew.getAnimatableInstanceCache().getManagerForId(instanceId);
                ResidentGeoBlend.of(manager).apply(manager, BLENDED, getAnimationProcessor().getRegisteredBones(),
                    entity.tickCount + state.getPartialTick());
            }
            if (entity instanceof ResidentEntity resident && ResidentAnimation.seated(resident)
                    && modelOf(resident).flatMap(ResidentLook.Model::seatedAnimation).isEmpty()) {
                // Old humanoid packs can ride without adding an authored animation. GeckoLib resets
                // these bones on dismount, so the ordinary idle/walk motion resumes normally.
                for (var bone : getAnimationProcessor().getRegisteredBones()) {
                    String name = bone.getName().replace("_", "").toLowerCase(java.util.Locale.ROOT);
                    if (name.equals("leftleg") || name.equals("legleft") || name.equals("rightleg")
                            || name.equals("legright")) {
                        bone.setRotX(-1.4137167F);
                        bone.setRotY(name.contains("left") ? -Mth.PI / 10 : Mth.PI / 10);
                    }
                }
            }
            EntityModelData look = state.getData(DataTickets.ENTITY_MODEL_DATA);
            if (look == null) {
                return;
            }
            String motion = entity instanceof ResidentEntity resident ? resident.workMotion().id() : "";
            boolean ownAnimation = entity instanceof ResidentEntity resident
                && modelOf(resident).map(model -> ResidentAnimation.leisure(resident, model).isPresent()
                    || ResidentAnimation.work(resident, model).isPresent()
                    || resident.isSleeping() && ResidentAnimation.sleep(model).isPresent()).orElse(false);
            float age = entity == null ? 0 : entity.tickCount + state.getPartialTick();
            if (!ownAnimation && (motion.equals("dining") || motion.equals("drinking"))) {
                // Keep the model's seated legs while bringing food to the mouth. Packs without
                // a dining clip otherwise show only their static ride pose throughout a meal.
                float wave = Mth.sin(age * 0.09F);
                for (var bone : getAnimationProcessor().getRegisteredBones()) {
                    switch (bone.getName().replace("_", "").toLowerCase(java.util.Locale.ROOT)) {
                        case "rightarm", "armright" -> bone.setRotX(-1.0F + wave * 0.18F);
                        case "rightforearm", "forearmright" -> bone.setRotX(-0.9F + wave * 0.12F);
                        case "leftarm", "armleft" -> bone.setRotX(-0.65F);
                        case "leftforearm", "forearmleft" -> bone.setRotX(-0.5F);
                        default -> { }
                    }
                }
            }
            if (entity instanceof ResidentEntity resident) {
                ResidentWeaponPoses.of(resident)
                    .ifPresent(
                    pose -> {
                        for (var bone : getAnimationProcessor().getRegisteredBones()) {
                            ResidentWeaponPoses.Arm arm =
                                switch (bone.getName().replace("_", "").toLowerCase(Locale.ROOT)) {
                                    case "rightarm", "armright" -> pose.right();
                                    case "leftarm", "armleft" -> pose.left();
                                    default -> null;
                                };
                            if (arm != null) {
                                bone.setRotX(-arm.pitch());
                                bone.setRotY(-arm.yaw());
                                bone.setRotZ(arm.roll());
                            }
                        }
                    });
            }
            if (entity instanceof ResidentEntity resident && resident.isSleeping()) {
                return;
            }
            headBone().ifPresent(head -> {
                head.setRotX((ownAnimation ? head.getRotX() : 0) + look.headPitch() * Mth.DEG_TO_RAD);
                head.setRotY((ownAnimation ? head.getRotY() : 0) + look.netHeadYaw() * Mth.DEG_TO_RAD);
                if (!ownAnimation && motion.equals("petting")) { head.setRotX(0.5F); }
                if (!ownAnimation && (motion.equals("dining") || motion.equals("drinking"))) { head.setRotX(head.getRotX() + 0.15F); }
            });
        }

        private Optional<GeoBone> headBone() {
            return getBone(HEAD_BONE).or(() -> getAnimationProcessor().getRegisteredBones().stream().map(GeoBone.class::cast)
                .filter(bone -> bone.getName().equalsIgnoreCase(HEAD_BONE))
                .findFirst());
        }

        @Override
        public ResourceLocation getModelResource(Crew crew, GeoRenderer<Crew> renderer) {
            return forCurrentEntity(renderer, ResidentLook.Model::geometry);
        }

        @Override
        public ResourceLocation getTextureResource(Crew crew, GeoRenderer<Crew> renderer) {
            return forCurrentEntity(renderer, ResidentLook.Model::texture);
        }

        private static ResourceLocation forCurrentEntity(
                GeoRenderer<Crew> renderer, Function<ResidentLook.Model, ResourceLocation> field) {
            Entity current = renderer instanceof GeoReplacedEntityRenderer<?, ?> replaced
                ? replaced.getCurrentEntity()
                : null;
            ResidentLook.Model model = current instanceof ResidentEntity resident
                ? modelOf(resident).orElseGet(ResidentGeoBackend::firstModelInPool)
                : firstModelInPool();
            return field.apply(model);
        }
    }
}
