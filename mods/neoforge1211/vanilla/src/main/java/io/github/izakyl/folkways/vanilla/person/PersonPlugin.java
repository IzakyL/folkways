package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.colony.api.PackKeeps;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import io.github.izakyl.folkways.vanilla.person.living.LivingEvents;
import io.github.izakyl.folkways.vanilla.person.living.MoodParticles;
import io.github.izakyl.folkways.vanilla.person.look.LookSet;
import io.github.izakyl.folkways.vanilla.person.look.ModelLibrary;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import io.github.izakyl.folkways.vanilla.person.look.ResidentModelPackets;
import io.github.izakyl.folkways.vanilla.person.look.ResidentModels;
import io.github.izakyl.folkways.vanilla.person.name.NamePool;
import io.github.izakyl.folkways.vanilla.person.name.ResidentNames;
import io.github.izakyl.folkways.vanilla.person.trait.Trait;
import io.github.izakyl.folkways.vanilla.person.trait.Traits;
import io.github.izakyl.folkways.vanilla.person.walk.Doorways;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

public final class PersonPlugin {

    private PersonPlugin() {
    }

    public static void install(IEventBus modBus) {
        PersonBody.register(modBus);
        MoodParticles.register(modBus);
        modBus.addListener(PersonBody::createAttributes);
        modBus.addListener(Declaring.class, PersonContent::declare);
        modBus.addListener(Relating.class, PersonContent::relate);
        modBus.addListener(Registering.class, PersonContent::enroll);
        modBus.addListener(RegisteringUi.class, PersonContent::editors);
        Shelves.register(ModelLibrary.SHELF, ModelLibrary.SKINS);
        modBus.addListener((DataPackRegistryEvent.NewRegistry event) -> {
            event.dataPackRegistry(ResidentLooks.REGISTRY, ResidentLook.CODEC, ResidentLook.CODEC);
            event.dataPackRegistry(LookSet.REGISTRY, LookSet.CODEC, LookSet.CODEC);
            event.dataPackRegistry(ResidentNames.REGISTRY, NamePool.CODEC, NamePool.CODEC);
            event.dataPackRegistry(Traits.REGISTRY, Trait.CODEC, Trait.CODEC);
        });
        modBus.addListener(LivingEvents::registerImmigration);
        PlayChannel.listen(modBus, ResidentModelPackets::register);
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) ->
            event.addListener((ResourceManagerReloadListener) ResidentModels::rescan));
        NeoForge.EVENT_BUS.addListener(LivingContent::exerted);
        LivingEvents.register();
        PackKeeps.add(LivingContent::rations);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                ResidentModelPackets.offerTo(player);
            }
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> ResidentModels.forgetServer());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> ResidentModels.forgetServer());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> Doorways.forgetServer());
        WorldEvents.onLeave(Doorways::onLeaveLevel);
        if (FMLEnvironment.dist.isClient()) {
            PersonClient.install(modBus);
        }
    }
}
