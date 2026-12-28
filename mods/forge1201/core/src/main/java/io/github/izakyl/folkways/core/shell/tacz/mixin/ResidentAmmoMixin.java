package io.github.izakyl.folkways.core.shell.tacz.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tacz.guns.item.ModernKineticGunScriptAPI;
import io.github.izakyl.folkways.core.combat.api.WeaponHands;
import io.github.izakyl.folkways.core.shell.tacz.TaczAmmoInventory;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Restrict only the gun script's inventory query. Ordinary automation still sees Forge's equipment slots.
@Mixin(value = ModernKineticGunScriptAPI.class, remap = false)
public abstract class ResidentAmmoMixin {
    @WrapOperation(method = {"consumeAmmoFromPlayer", "hasAmmoToConsume"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;getCapability("
            + "Lnet/minecraftforge/common/capabilities/Capability;Lnet/minecraft/core/Direction;)"
            + "Lnet/minecraftforge/common/util/LazyOptional;"))
    private LazyOptional<?> folkways$rounds(LivingEntity shooter, Capability<?> capability, Direction side,
            Operation<LazyOptional<?>> original) {
        if (shooter instanceof WeaponHands hands && capability == ForgeCapabilities.ITEM_HANDLER) {
            return LazyOptional.of(() -> new TaczAmmoInventory(hands));
        }
        return original.call(shooter, capability, side);
    }
}
