package io.github.izakyl.folkways.vanilla.warfare;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.shell.warfare.WarfareAirfields;
import io.github.izakyl.folkways.core.shell.warfare.WarfareVehicles;
import io.github.izakyl.folkways.core.shell.warfare.WarfareWeapons;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class WarfareResidentIntegration {
    private WarfareResidentIntegration() {
    }

    public static void install(IEventBus bus) {
        if (FMLEnvironment.dist.isClient()) {
            WarfarePoses.install();
        }
        WarfareVehicles.gameplay(new WarfareCrew());
        WarfareAirfields.install(new VehicleAirports());
        bus.addListener((Declaring event) -> WarfareWeapons.register(WarfareRoster.ALL));
        bus.addListener(WarfareCrew::declare);
        bus.addListener(WarfareStations::declare);
        bus.addListener(WarfareStations::enroll);
        WorldEvents.onLeave((level, entity) -> WarfareStations.left(entity));
    }

    static IEnergyStorage energy(ItemStack stack) {
        return stack.getCapability(ForgeCapabilities.ENERGY).orElse(null);
    }
}
