package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.build.api.BuildingCompletion;
import io.github.izakyl.folkways.core.colony.api.ClaimProtection;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;

public final class DamageControlPlugin {
    private DamageControlPlugin() {
    }

    public static void install(IEventBus bus) {
        ClaimProtection.register((server, colony, cell, block) ->
            colony.service(DamageControlContent.ID, DamageControlPresence.class)
                .filter(presence -> presence.restores(cell, block)).isPresent());
        BuildingCompletion.listen(DamageControlPresence::built);
        bus.addListener(DamageControlCommands::register);
        bus.addListener(Declaring.class, DamageControlContent::declare);
        bus.addListener(Registering.class, DamageControlContent::enroll);
        bus.addListener(Registering.class, DamageControlPresence::enrollPanel);
        if (FMLEnvironment.dist.isClient()) {
            bus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(DamageControlScene::declare));
            bus.addListener(DamageControlMarks::install);
        }
    }
}
