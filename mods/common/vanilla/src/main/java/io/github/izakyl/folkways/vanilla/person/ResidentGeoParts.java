package io.github.izakyl.folkways.vanilla.person;

import java.util.Locale;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.EquipmentSlot;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;

final class ResidentGeoParts {
    private ResidentGeoParts() {
    }

    // The largest of a bone's own cubes; its children are limbs and ornaments.
    static GeoCube largest(java.util.stream.Stream<GeoCube> cubes) {
        return cubes
            .max(java.util.Comparator.comparingDouble(cube -> cube.size().x * cube.size().y * cube.size().z))
            .orElse(null);
    }

    // {minX, maxX, minY, maxY, minZ, maxZ} of a cube, in blocks.
    static float[] bounds(GeoCube cube) {
        float[] box = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE,
            -Float.MAX_VALUE};
        for (GeoQuad quad : cube.quads()) {
            if (quad == null) {
                continue;
            }
            for (GeoVertex vertex : quad.vertices()) {
                var at = vertex.position();
                box[0] = Math.min(box[0], at.x); box[1] = Math.max(box[1], at.x);
                box[2] = Math.min(box[2], at.y); box[3] = Math.max(box[3], at.y);
                box[4] = Math.min(box[4], at.z); box[5] = Math.max(box[5], at.z);
            }
        }
        return box;
    }

    static float ratio(double size, float standard) {
        return size > 0.0 && Double.isFinite(size) ? (float) (size / standard) : 1.0F;
    }

    // These conventional humanoid bone names cover the distributed YSM models. An arbitrary custom
    // geometry without these anchors keeps its own shape; it is never assigned a guessed body part.
    enum Part {
        HEAD(8, 8, 8, EquipmentSlot.HEAD),
        BODY(8, 12, 4, EquipmentSlot.CHEST, EquipmentSlot.LEGS),
        LEFT_ARM(4, 12, 4, EquipmentSlot.CHEST),
        RIGHT_ARM(4, 12, 4, EquipmentSlot.CHEST),
        LEFT_LEG(4, 12, 4, EquipmentSlot.LEGS, EquipmentSlot.FEET),
        RIGHT_LEG(4, 12, 4, EquipmentSlot.LEGS, EquipmentSlot.FEET);

        final float width;
        final float height;
        final float depth;
        final EquipmentSlot[] slots;

        Part(float width, float height, float depth, EquipmentSlot... slots) {
            this.width = width;
            this.height = height;
            this.depth = depth;
            this.slots = slots;
        }

        ModelPart in(HumanoidModel<?> model) {
            return switch (this) {
                case HEAD -> model.head;
                case BODY -> model.body;
                case LEFT_ARM -> model.leftArm;
                case RIGHT_ARM -> model.rightArm;
                case LEFT_LEG -> model.leftLeg;
                case RIGHT_LEG -> model.rightLeg;
            };
        }

        static Part of(String name) {
            return switch (name.toLowerCase(Locale.ROOT).replace("_", "")) {
                case "head" -> HEAD;
                case "body", "upperbody", "upbody" -> BODY;
                case "leftarm" -> LEFT_ARM;
                case "rightarm" -> RIGHT_ARM;
                case "leftleg" -> LEFT_LEG;
                case "rightleg" -> RIGHT_LEG;
                default -> null;
            };
        }
    }
}
