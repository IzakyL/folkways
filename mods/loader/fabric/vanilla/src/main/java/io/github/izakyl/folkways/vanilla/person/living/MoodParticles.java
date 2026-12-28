package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;

public final class MoodParticles {
    public static final Supplier<SimpleParticleType> HAPPY = type();
    public static final Supplier<SimpleParticleType> SAD = type();
    public static final Supplier<SimpleParticleType> PLUS = type();
    public static final Supplier<SimpleParticleType> MINUS = type();

    private MoodParticles() {
    }

    private static Supplier<SimpleParticleType> type() {
        SimpleParticleType particle = FabricParticleTypes.simple();
        return () -> particle;
    }

    public static void register() {
        register("mood_happy", HAPPY.get());
        register("mood_sad", SAD.get());
        register("mood_plus", PLUS.get());
        register("mood_minus", MINUS.get());
    }

    private static void register(String name, SimpleParticleType type) {
        Registry.register(BuiltInRegistries.PARTICLE_TYPE, PlatformIds.of("folkways_vanilla", name), type);
    }
}
