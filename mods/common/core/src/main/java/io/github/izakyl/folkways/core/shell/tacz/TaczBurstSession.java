package io.github.izakyl.folkways.core.shell.tacz;

import io.github.izakyl.folkways.core.combat.api.WeaponHands;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Binds native delayed burst tasks to the resident's current gun loan. */
public final class TaczBurstSession {

    private static final Map<LivingEntity, TaczWeaponAttack> ACTIVE = new IdentityHashMap<>();

    private TaczBurstSession() {
    }

    static void claim(LivingEntity body, TaczWeaponAttack attack) {
        ACTIVE.put(body, attack);
    }

    static void release(LivingEntity body, TaczWeaponAttack attack) {
        ACTIVE.remove(body, attack);
    }

    public static BooleanSupplier capture(LivingEntity shooter, ItemStack gun, BooleanSupplier task) {
        if (WeaponHands.of(shooter).isEmpty()) {
            return task;
        }
        TaczWeaponAttack loan = ACTIVE.get(shooter);
        return () -> loan != null && ACTIVE.get(shooter) == loan && loan.burstActive() && task.getAsBoolean();
    }
}
