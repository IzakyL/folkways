package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.colony.api.PackKeeps;
import io.github.izakyl.folkways.core.extension.api.Declaring;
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
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.DataPackRegistryEvent;

public final class PersonPlugin {

    private PersonPlugin() {
    }

    public static void install(IEventBus modBus) {
        MoodParticles.register(modBus);

        modBus.addListener(PersonContent::declare);
        modBus.addListener(PersonContent::relate);
        modBus.addListener(PersonContent::enroll);
        modBus.addListener(PersonContent::editors);
        modBus.addListener((Declaring event) -> Shelves.register(ModelLibrary.SHELF, ModelLibrary.SKINS));
        modBus.addListener((DataPackRegistryEvent.NewRegistry event) -> {
            event.dataPackRegistry(ResidentLooks.REGISTRY, ResidentLook.CODEC, ResidentLook.CODEC);
            event.dataPackRegistry(LookSet.REGISTRY, LookSet.CODEC, LookSet.CODEC);
            event.dataPackRegistry(ResidentNames.REGISTRY, NamePool.CODEC, NamePool.CODEC);
            event.dataPackRegistry(Traits.REGISTRY, Trait.CODEC, Trait.CODEC);
        });
        modBus.addListener(LivingEvents::registerImmigration);
        PlayChannel.listen(modBus, ResidentModelPackets::register);
        MinecraftForge.EVENT_BUS.addListener((AddReloadListenerEvent event) ->
            event.addListener((ResourceManagerReloadListener) ResidentModels::rescan));
        MinecraftForge.EVENT_BUS.addListener(LivingContent::exerted);
        LivingEvents.register();
        modBus.addListener((Declaring event) -> PackKeeps.add(LivingContent::rations));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                ResidentModelPackets.offerTo(player);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> ResidentModels.forgetServer());
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> ResidentModels.forgetServer());
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> Doorways.forgetServer());
        WorldEvents.onLeave(Doorways::onLeaveLevel);
        if (FMLEnvironment.dist.isClient()) {
            PersonClient.install(modBus);
        }
    }
}
