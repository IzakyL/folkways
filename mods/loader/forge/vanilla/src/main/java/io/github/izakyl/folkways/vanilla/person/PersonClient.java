package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.living.HouseholdScene;
import io.github.izakyl.folkways.vanilla.person.living.MoodParticles;
import io.github.izakyl.folkways.vanilla.person.living.client.MoodFaceParticle;
import io.github.izakyl.folkways.vanilla.person.look.ClientResidentModels;
import io.github.izakyl.folkways.vanilla.person.look.ModelPacks;
import io.github.izakyl.folkways.vanilla.person.look.PersonPortrait;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

final class PersonClient {

    private PersonClient() {
    }

    static void install(IEventBus modBus) {
        modBus.addListener(PersonClient::registerRenderers);
        modBus.addListener(CastLineDrawing::install);
        modBus.addListener(ModelPacks::addModelPacks);
        modBus.addListener(PersonClient::registerParticles);
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(ResidentsScene::declare));
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(HouseholdScene::declare));
        modBus.addListener((FMLClientSetupEvent event) -> PersonPortrait.install());
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) ->
            ClientResidentModels.onLoggingOut());
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(PersonBody.RESIDENT.get(), ResidentRenderer::new);
    }

    private static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(MoodParticles.HAPPY.get(), sprites -> (type, level, x, y, z, dx, dy, dz) ->
            MoodFaceParticle.create(level, x, y, z, true, sprites));
        event.registerSpriteSet(MoodParticles.SAD.get(), sprites -> (type, level, x, y, z, dx, dy, dz) ->
            MoodFaceParticle.create(level, x, y, z, false, sprites));
        event.registerSpriteSet(MoodParticles.PLUS.get(), sprites -> (type, level, x, y, z, dx, dy, dz) ->
            MoodFaceParticle.create(level, x, y, z, true, sprites));
        event.registerSpriteSet(MoodParticles.MINUS.get(), sprites -> (type, level, x, y, z, dx, dy, dz) ->
            MoodFaceParticle.create(level, x, y, z, false, sprites));
    }
}
