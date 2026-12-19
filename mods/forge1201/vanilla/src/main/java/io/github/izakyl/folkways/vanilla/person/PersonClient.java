package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.living.HouseholdScene;
import io.github.izakyl.folkways.vanilla.person.look.ClientMaidModels;
import io.github.izakyl.folkways.vanilla.person.look.ClientResidentModels;
import io.github.izakyl.folkways.vanilla.person.look.ModelPacks;
import io.github.izakyl.folkways.vanilla.person.look.PersonPortrait;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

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
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) ->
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
