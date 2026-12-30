package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Visibility;
import io.github.izakyl.folkways.core.combat.api.LandingSites;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.RuntimeFacilities;
import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.facility.api.control.ResourceKind;
import io.github.izakyl.folkways.core.work.api.Seating;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

final class WarfareFacilities {
    private static final List<String> ORDERS = Arrays.stream(WarfareHelm.Order.values())
        .map(order -> order.key() + "/").toList();

    private WarfareFacilities() {
    }

    static void install() {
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
        RuntimeFacilities.register(WarfareFacilities::facility);
        Controls.register(WarfareDrive.ID, Controls.SPECIFIC, WarfareFacilities::drivePart, WarfareDrive::at);
        Controls.register(WarfareMount.ID, Controls.SPECIFIC,
            part -> part.startsWith(WarfareMount.AIM + "/") || part.startsWith(WarfareTrigger.FIRE + "/")
                || part.startsWith(WarfareLaying.TARGET + "/"), WarfareMount::at);
        Ports.register(ResourceKind.ITEM, WarfareMount.ID, Ports.SPECIFIC,
            part -> part.startsWith(WarfareAmmo.AMMO + "/") || part.startsWith(WarfareBreech.BREECH + "/"),
            (level, cell) -> {
                List<Port<ItemStack>> found = new ArrayList<>(WarfareAmmo.at(level, cell));
                found.addAll(WarfareBreech.at(level, cell));
                return found;
            });
        Seating.register(WarfareSeating.ID, Seating.SPECIFIC, new WarfareSeating());
    }

    private static boolean drivePart(String part) {
        if (part.startsWith("destination/")) return true;
        for (String order : ORDERS) {
            if (part.startsWith(order)) return true;
        }
        return false;
    }

    private static Optional<RuntimeFacilities.RuntimeFacility> facility(Colony colony, Entity entity) {
        if (!(entity instanceof VehicleEntity vehicle) || vehicle.isWreck() || vehicle.getLocked()) {
            return Optional.empty();
        }
        return WarfareMount.emplacement(vehicle) ? WarfarePrefabs.station(colony, vehicle)
            : WarfarePrefabs.hull(colony, vehicle);
    }
}
