package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.living.MoodParticles;
import io.github.izakyl.folkways.vanilla.person.living.client.MoodFaceParticle;
import io.github.izakyl.folkways.vanilla.person.look.ClientResidentModels;
import io.github.izakyl.folkways.vanilla.person.look.PersonPortrait;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.core.particles.SimpleParticleType;

public final class PersonClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(PersonBody.RESIDENT.get(), ResidentRenderer::new);
        CastLineDrawing.install();
        PersonPortrait.install();
        particle(MoodParticles.HAPPY.get(), true);
        particle(MoodParticles.SAD.get(), false);
        particle(MoodParticles.PLUS.get(), true);
        particle(MoodParticles.MINUS.get(), false);
        ClientPlayConnectionEvents.DISCONNECT.register((connection, client) -> ClientResidentModels.onLoggingOut());
    }

    private static void particle(SimpleParticleType type, boolean positive) {
        ParticleFactoryRegistry.getInstance().register(type, sprites -> (particle, level, x, y, z, dx, dy, dz) ->
            MoodFaceParticle.create(level, x, y, z, positive, sprites));
    }
}
