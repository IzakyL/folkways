package io.github.izakyl.folkways.core.shell.create;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.shell.create.build.CreateSchematicPlacement;
import io.github.izakyl.folkways.core.shell.create.control.CreateLinkages;
import io.github.izakyl.folkways.core.shell.create.rail.RailCargo;
import io.github.izakyl.folkways.core.shell.create.rail.RailDrive;
import io.github.izakyl.folkways.core.shell.create.rail.domain.Trackways;
import io.github.izakyl.folkways.core.shell.create.rail.passage.RailPassage;
import io.github.izakyl.folkways.core.work.api.SchematicPrinter;
import io.github.izakyl.folkways.core.world.api.Keepouts;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class CreateIntegration {
    public static final String CONFIG = "folkways_core-create-server.toml";

    private CreateIntegration() {
    }

    public static void install(IEventBus bus, FMLJavaModLoadingContext container) {
        RailCargo.install();
        RailDrive.install();
        container.registerConfig(ModConfig.Type.SERVER, FolkwaysCreateConfig.SPEC, CONFIG);
        CreateServices.installMachines();
        CreateLinkages.install();
        SchematicPrinter.install(new CreateSchematicPlacement());
        bus.addListener((Declaring event) -> event.passage(new RailPassage()));
        bus.addListener((FMLCommonSetupEvent event) ->
            event.enqueueWork(() -> Keepouts.install(Trackways.class, new Trackways())));
        var services = new CreateServices();
        var events = MinecraftForge.EVENT_BUS;
        events.addListener((ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                services.tick(event.getServer());
            }
        });
        events.addListener((ServerStoppedEvent event) -> services.stop());
    }
}
