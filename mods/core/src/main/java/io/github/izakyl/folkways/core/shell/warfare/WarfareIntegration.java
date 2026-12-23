package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.LandingSites;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.RuntimeFacilities;
import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.facility.api.control.ResourceKind;
import io.github.izakyl.folkways.core.work.api.Seating;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;

public final class WarfareIntegration {
    private WarfareIntegration() {
    }

    public static void install(IEventBus bus) {
        bus.addListener(Declaring.class, event -> Vehicles.register(WarfareVehicles.provider()));
        LandingSites.registerFacilities(new LandingSites.Facilities() {
            @Override
            public List<LandingSites.Catapult> catapults(ServerLevel level,
                                                        LandingSites.Site runway) {
                return VehicleCatapults.scan(level, runway);
            }

            @Override
            public void retain(ServerLevel level, List<LandingSites.Site> sites) {
                VehicleCatapults.retain(level, sites);
            }
        });
        RuntimeFacilities.register(WarfareIntegration::facility);
        Controls.register(WarfareDrive.ID, Controls.SPECIFIC, WarfareDrive::at);
        Controls.register(WarfareMount.ID, Controls.SPECIFIC, WarfareMount::at);
        Ports.register(ResourceKind.ITEM, WarfareMount.ID, Ports.SPECIFIC, (level, cell) -> {
            List<Port<ItemStack>> found = new ArrayList<>(WarfareAmmo.at(level, cell));
            found.addAll(WarfareBreech.at(level, cell));
            return found;
        });
        Seating.register(WarfareSeating.ID, Seating.SPECIFIC, new WarfareSeating());
        NeoForge.EVENT_BUS.addListener(VehicleCatapults::tick);
        NeoForge.EVENT_BUS.addListener(VehicleCatapults::unload);
        NeoForge.EVENT_BUS.addListener(WarfareVehicles::tick);
        NeoForge.EVENT_BUS.addListener(WarfareVehicles::left);
        NeoForge.EVENT_BUS.addListener(WarfareWeapons::ticked);
        NeoForge.EVENT_BUS.addListener(WarfareMount::turn);
        NeoForge.EVENT_BUS.addListener(WarfareExplosions::joined);
    }

    private static Optional<RuntimeFacilities.RuntimeFacility> facility(Colony colony, Entity entity) {
        if (!(entity instanceof VehicleEntity vehicle) || vehicle.isWreck() || vehicle.getLocked()) {
            return Optional.empty();
        }
        return WarfareMount.emplacement(vehicle) ? WarfarePrefabs.station(colony, vehicle)
            : WarfarePrefabs.hull(colony, vehicle);
    }
}
