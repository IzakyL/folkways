package io.github.izakyl.folkways.core.shell.warfare.mixin;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.entity.vehicle.utils.VehicleMotionUtils;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A part overhead, such as a wing lower than a resident is tall, pushes the resident down without looking at what is
 * underfoot, and takes away the fall that would tell it that it stands on something. Residents walk up to hulls to
 * board them, so the push stops at the floor.
 */
@Mixin(value = VehicleMotionUtils.class, remap = false)
public abstract class VehicleFootroomMixin {
    @WrapOperation(method = "supportEntities", at = @At(value = "INVOKE",
        target = "Lcom/atsuishio/superbwarfare/entity/vehicle/utils/VehicleMotionUtils;handleEntityObbCollision("
            + "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;"
            + "Lnet/minecraft/world/entity/Entity;)V"))
    private static void folkways$keepOnFloor(VehicleMotionUtils utils, VehicleEntity vehicle, Entity entity,
                                             Operation<Void> original) {
        if (Bodies.of(entity).isEmpty()) {
            original.call(utils, vehicle, entity);
            return;
        }
        double height = entity.getY();
        double fall = entity.getDeltaMovement().y;
        original.call(utils, vehicle, entity);
        double pushed = entity.getY() - height;
        if (pushed < 0) {
            var before = entity.getBoundingBox().move(0, -pushed, 0);
            double free = Entity.collideBoundingBox(entity, new Vec3(0, pushed, 0), before, entity.level(), List.of()).y;
            entity.setPos(entity.getX(), height + free, entity.getZ());
        }
        Vec3 motion = entity.getDeltaMovement();
        if (fall < 0 && motion.y > fall && entity.getY() <= height) {
            entity.setDeltaMovement(motion.x, fall, motion.z);
        }
    }
}
