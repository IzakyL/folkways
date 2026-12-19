package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.living.HouseholdScene;
import io.github.izakyl.folkways.vanilla.person.look.ClientMaidModels;
import io.github.izakyl.folkways.vanilla.person.look.ClientResidentModels;
import io.github.izakyl.folkways.vanilla.person.look.ModelPacks;
import io.github.izakyl.folkways.vanilla.person.look.PersonPortrait;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;

final class PersonClient {

    private PersonClient() {
    }

    static void install(IEventBus modBus) {
        modBus.addListener(PersonClient::registerRenderers);
        modBus.addListener(CastLineRenderer::install);
        modBus.addListener(PersonClient::addModelPack);
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(ResidentsScene::declare));
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(HouseholdScene::declare));
        modBus.addListener((FMLClientSetupEvent event) -> PersonPortrait.install());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) ->
            ClientResidentModels.onLoggingOut());
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(PersonBody.RESIDENT.get(), ResidentRenderer::new);
    }

    private static void addModelPack(AddPackFindersEvent event) {
        ModelPacks.addResidentPack(event);
        ClientMaidModels.addPackFinder(event);
    }
}
