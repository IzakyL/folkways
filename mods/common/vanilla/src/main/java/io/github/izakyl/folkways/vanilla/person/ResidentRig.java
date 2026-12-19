package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import io.github.izakyl.folkways.vanilla.person.look.ResidentMolang;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.data.EntityModelData;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

final class ResidentRig extends ResidentGeoModel {
    private static List<ResidentLook.Model> loadedModels() {
        return ResidentLooks.modelsInPool(Minecraft.getInstance().level).stream()
            .filter(ResidentGeoBackend::loaded)
            .toList();
    }

    static Optional<ResidentLook.Model> modelOf(ResidentEntity resident) {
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

    private static final String HEAD_BONE = "head";
    ResidentLook.Model currentModel;

    @Override
    void queries(ResidentEntity resident, EntityModelData head, double animTime, float partialTick) {
        for (ResidentMolang query : ResidentMolang.values()) {
            double value = query.value(resident, head == null ? 0 : head.headPitch(),
                head == null ? 0 : head.netHeadYaw(), animTime, partialTick);
            setVariable(query.variable(), () -> value);
        }
        // TLM's bone_rot is a live struct: a later helper bone can read rotations applied earlier in
        // this animation pass. Resolve lazily, and return zero when another model lacks that bone.
        ResidentMolang.boneRotations().forEach((variable, query) -> setVariable(variable,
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
    void pose(Entity entity, EntityModelData look, float partialTick) {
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
        if (look == null) {
            return;
        }
        String motion = entity instanceof ResidentEntity resident ? resident.workMotion().id() : "";
        boolean ownAnimation = entity instanceof ResidentEntity resident
            && modelOf(resident).map(model -> ResidentAnimation.leisure(resident, model).isPresent()
                || ResidentAnimation.work(resident, model).isPresent()
                || resident.isSleeping() && ResidentAnimation.sleep(model).isPresent()).orElse(false);
        float age = entity == null ? 0 : entity.tickCount + partialTick;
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
            ? modelOf(resident).orElseGet(ResidentRig::firstModelInPool)
            : firstModelInPool();
        return field.apply(model);
    }
}
