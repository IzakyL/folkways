package io.github.izakyl.folkways.vanilla.person;

import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.geckolib.renderer.base.PerBoneRender;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.GeoRenderLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoParts.Part;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoRenderer.State;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

final class ResidentGeoArmorLayer extends GeoRenderLayer<Crew, ResidentEntity, State> {
    private final EquipmentLayerRenderer equipment;
    private final Map<Part, Map<EquipmentSlot, Anchor>> models = new EnumMap<>(Part.class);

    ResidentGeoArmorLayer(ResidentGeoBackend backend, EntityRendererProvider.Context context) {
        super(backend);
        equipment = context.getEquipmentRenderer();
        for (Part part : Part.values()) {
            var slots = new EnumMap<EquipmentSlot, Anchor>(EquipmentSlot.class);
            for (EquipmentSlot slot : part.slots) {
                slots.put(slot, new Anchor(context.bakeLayer(ModelLayers.PLAYER_ARMOR.get(slot)), part));
            }
            models.put(part, slots);
        }
    }

    // The collector may draw different limbs later. Give each submission its own fixed pivot.
    private static final class Anchor extends HumanoidModel<State> {
        private final Part part;

        Anchor(ModelPart root, Part part) {
            super(root);
            this.part = part;
        }

        @Override
        public void setupAnim(State state) {
            resetPose();
            head.visible = body.visible = leftArm.visible = rightArm.visible = leftLeg.visible = rightLeg.visible = false;
            var anchor = part.in(this);
            anchor.visible = true;
            anchor.setPos(0, 0, 0);
            anchor.setRotation(0, 0, 0);
        }
    }

    @Override
    public void addPerBoneRender(RenderPassInfo<State> pass, BiConsumer<GeoBone, PerBoneRender<State>> tasks) {
        var drawn = EnumSet.noneOf(Part.class);
        for (GeoBone bone : pass.model().boneLookup().get().values()) {
            Part part = Part.of(bone.name());
            if (part != null) {
                tasks.accept(bone, (info, target, collector) -> {
                    if (!hidden(target) && drawn.add(part)) {
                        submit(info, target, part, collector);
                    }
                });
            }
        }
    }

    private void submit(RenderPassInfo<State> pass, GeoBone bone, Part part, SubmitNodeCollector collector) {
        State state = pass.renderState();
        var pose = pass.poseStack();
        anchor(pose, bone, part);
        for (EquipmentSlot slot : part.slots) {
            ItemStack stack = switch (slot) {
                case HEAD -> state.headEquipment;
                case CHEST -> state.chestEquipment;
                case LEGS -> state.legsEquipment;
                case FEET -> state.feetEquipment;
                default -> ItemStack.EMPTY;
            };
            if (!HumanoidArmorLayer.shouldRender(stack, slot)) continue;
            var asset = stack.get(DataComponents.EQUIPPABLE).assetId().orElseThrow();
            var type = slot == EquipmentSlot.LEGS ? LayerType.HUMANOID_LEGGINGS : LayerType.HUMANOID;
            equipment.renderLayers(type, asset, models.get(part).get(slot), state, stack, pose, collector,
                pass.packedLight(), state.outlineColor);
        }
    }

    static boolean hidden(GeoBone bone) {
        return bone.frameSnapshot != null && bone.frameSnapshot.isHidden();
    }

    static boolean anchor(PoseStack pose, GeoBone bone, Part part) {
        GeoCube cube = bone instanceof CuboidGeoBone cuboid
            ? ResidentGeoParts.largest(Arrays.stream(cuboid.cubes)) : null;
        if (part == Part.BODY && cube != null) {
            bone.translateAwayFromPivotPoint(pose);
            float[] box = ResidentGeoParts.bounds(cube);
            pose.translate((box[0] + box[1]) / 2, box[3], (box[4] + box[5]) / 2);
        }
        pose.scale(-1, -1, 1);
        if (cube == null) return false;
        var size = cube.size();
        pose.scale(ResidentGeoParts.ratio(size.x, part.width), ResidentGeoParts.ratio(size.y, part.height),
            ResidentGeoParts.ratio(size.z, part.depth));
        return true;
    }
}
