package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.colony.api.PackKeeps;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.ui.Bay;
import io.github.izakyl.folkways.core.front.api.ui.Editor;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.vanilla.person.fear.FearContent;
import io.github.izakyl.folkways.vanilla.person.living.Housing;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import io.github.izakyl.folkways.vanilla.person.living.LivingInlay;
import io.github.izakyl.folkways.vanilla.person.living.MoodSparks;
import io.github.izakyl.folkways.vanilla.person.look.LookPool;
import io.github.izakyl.folkways.vanilla.person.look.LookSet;
import io.github.izakyl.folkways.vanilla.person.look.LooksPage;
import io.github.izakyl.folkways.vanilla.person.look.ModelLibrary;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import io.github.izakyl.folkways.vanilla.person.look.ResidentModelPackets;
import io.github.izakyl.folkways.vanilla.person.look.ResidentModels;
import io.github.izakyl.folkways.vanilla.person.name.NamesPage;
import io.github.izakyl.folkways.vanilla.person.name.ResidentNames;
import io.github.izakyl.folkways.vanilla.person.ride.Riding;
import io.github.izakyl.folkways.vanilla.person.walk.BreathingPresence;
import io.github.izakyl.folkways.vanilla.person.walk.Doorways;
import io.github.izakyl.folkways.vanilla.person.walk.Walking;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;

public final class PersonPlugin {

    private static final ResourceLocation WORK_DEFAULTS =
        new ResourceLocation("folkways_vanilla", "work_defaults");
    private static final ResourceLocation NAMES = new ResourceLocation("folkways_vanilla", "names");
    private static final ResourceLocation LOOKS = new ResourceLocation("folkways_vanilla", "looks");

    private PersonPlugin() {
    }

    public static void install(IEventBus modBus) {

        MoodSparks.register(modBus);

        modBus.addListener((Declaring event) -> {
            event.locomotion(Walking.INSTANCE);
            event.locomotion(Riding.INSTANCE);
            PersonContent.declare(event);
            PersonBody.declare(event);
            LivingContent.declare(event);
            FearContent.declare(event);
            BreathingPresence.declare(event);
        });
        modBus.addListener(PersonBody::relate);
        modBus.addListener((Registering event) -> {
            PersonContent.enroll(event);
            LivingContent.enroll(event);
        });
        modBus.addListener((RegisteringUi event) -> {
            event.inlay(Bay.RESIDENT, LookPool.OWNER, PersonInlay::new);
            event.inlay(Bay.RESIDENT, LivingContent.ID, LivingInlay::new);
            event.outline(Housing::pillow);
            event.editor(ColonyPanel.Page.RESIDENTS, new Editor(WORK_DEFAULTS, "folkways.tab.work_defaults",
                new ResourceLocation("iron_pickaxe"), 420, 260, WorkDefaultsPage::new));
            event.editor(ColonyPanel.Page.RESIDENTS, new Editor(NAMES, "folkways.tab.names",
                new ResourceLocation("name_tag"), NamesPage::new));
            event.editor(ColonyPanel.Page.RESIDENTS, new Editor(LOOKS, "folkways.tab.looks",
                new ResourceLocation("player_head"), LooksPage::new));
        });
        modBus.addListener((Declaring event) -> Shelves.register(ModelLibrary.SHELF, ModelLibrary.SKINS));
        modBus.addListener(ResidentLooks::registerDataPackRegistry);
        modBus.addListener(LookSet::registerDataPackRegistry);
        modBus.addListener(ResidentNames::registerDataPackRegistry);
        modBus.addListener(io.github.izakyl.folkways.vanilla.person.trait.Traits::register);
        modBus.addListener(io.github.izakyl.folkways.vanilla.person.living.ImmigrationTier::register);
        modBus.addListener(ResidentModelPackets::registerPayloads);
        MinecraftForge.EVENT_BUS.addListener(ResidentModels::onAddReloadListener);
        MinecraftForge.EVENT_BUS.addListener(LivingContent::exerted);
        MinecraftForge.EVENT_BUS.addListener(LivingContent::damaged);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, LivingContent::monsterSlain);
        MinecraftForge.EVENT_BUS.addListener(LivingContent::petRemoved);
        modBus.addListener((Declaring event) -> PackKeeps.add(LivingContent::rations));
        MinecraftForge.EVENT_BUS.addListener(ResidentModelPackets::onPlayerLoggedIn);
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> ResidentModels.forgetServer());
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> ResidentModels.forgetServer());
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> Doorways.forgetServer());
        MinecraftForge.EVENT_BUS.addListener(Doorways::onLeaveLevel);
        if (FMLEnvironment.dist.isClient()) {
            PersonClient.install(modBus);
        }
    }
}
