package io.github.izakyl.folkways.vanilla.person.living;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;

// A new mood event gives nearby players a brief, readable face over the resident's head.
public final class MoodSparks {
    private static final double RANGE_SQR = 32.0D * 32.0D;
    private static final DeferredRegister<ParticleType<?>> TYPES =
        DeferredRegister.create(Registries.PARTICLE_TYPE, "folkways_vanilla");
    public static final java.util.function.Supplier<SimpleParticleType> HAPPY =
        TYPES.register("mood_happy", () -> new SimpleParticleType(false));
    public static final java.util.function.Supplier<SimpleParticleType> SAD =
        TYPES.register("mood_sad", () -> new SimpleParticleType(false));

    public static final java.util.function.Supplier<SimpleParticleType> PLUS =
        TYPES.register("mood_plus", () -> new SimpleParticleType(false));
    public static final java.util.function.Supplier<SimpleParticleType> MINUS =
        TYPES.register("mood_minus", () -> new SimpleParticleType(false));

    private MoodSparks() {
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }

    static void show(ServerLevel level, LivingEntity resident, boolean better) {
        double y = resident.getY() + resident.getBbHeight() + 0.4D;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(resident) <= RANGE_SQR) {
                level.sendParticles(player, (better ? HAPPY : SAD).get(), false,
                    resident.getX(), y, resident.getZ(), 2, 0.20D, 0.08D, 0.20D, 0);
                level.sendParticles(player, (better ? PLUS : MINUS).get(), false,
                    resident.getX(), y + 0.10D, resident.getZ(), 3, 0.24D, 0.12D, 0.24D, 0);
            }
        }
    }
}
