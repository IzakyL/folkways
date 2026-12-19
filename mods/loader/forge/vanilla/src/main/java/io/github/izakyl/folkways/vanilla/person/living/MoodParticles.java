package io.github.izakyl.folkways.vanilla.person.living;

import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;

public final class MoodParticles {
    private static final DeferredRegister<ParticleType<?>> TYPES =
        DeferredRegister.create(Registries.PARTICLE_TYPE, "folkways_vanilla");
    public static final Supplier<SimpleParticleType> HAPPY =
        TYPES.register("mood_happy", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> SAD =
        TYPES.register("mood_sad", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> PLUS =
        TYPES.register("mood_plus", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> MINUS =
        TYPES.register("mood_minus", () -> new SimpleParticleType(false));

    private MoodParticles() {
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }
}
