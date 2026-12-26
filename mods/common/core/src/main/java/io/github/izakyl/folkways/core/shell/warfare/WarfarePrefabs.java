package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.entity.vehicle.MortarEntity;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.init.ModItems;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Visibility;
import io.github.izakyl.folkways.core.combat.api.LandingSites;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.facility.api.Crew;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.DefinitionCodec;
import io.github.izakyl.folkways.core.facility.api.Routine;
import io.github.izakyl.folkways.core.facility.api.Routines;
import io.github.izakyl.folkways.core.facility.api.RuntimeFacilities;
import io.github.izakyl.folkways.core.facility.api.control.Control;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * The facilities Superb Warfare vehicles come with: a mobile hull the colony owns, operated from its driver's seat, and
 * a gun position the colony has taken up as a weapon station. Their cards only run routines over the vehicle's
 * controls, as the card of an authored facility does.
 */
final class WarfarePrefabs {
    private static final String UNIT = "folkways.rts.unit.";
    private static final String STATION = "folkways.warfare.station.";

    private static final int MOST_AIRPORTS = 64;
    private static final Map<ServerLevel, Known> AIRPORTS = new WeakHashMap<>();

    private final Map<String, Routine.Use> routines = new LinkedHashMap<>();
    private final List<Card.Element> card = new ArrayList<>();

    private WarfarePrefabs() {
    }

    static Optional<RuntimeFacilities.RuntimeFacility> hull(Colony colony, VehicleEntity vehicle) {
        if (VehicleSeats.owner(vehicle).filter(colony.id()::equals).isEmpty()) {
            return Optional.empty();
        }
        Map<String, Control> controls = new LinkedHashMap<>();
        controls.put("destination", new WarfareDrive(vehicle));
        Set<WarfareHelm.Order> orders = EnumSet.noneOf(WarfareHelm.Order.class);
        for (WarfareHelm control : WarfareHelm.of(vehicle)) {
            orders.add(control.order());
            controls.put(control.order().key(), control);
        }
        supply(vehicle, controls);
        WarfarePrefabs prefab = new WarfarePrefabs();
        prefab.driven(WarfareVehicles.airframe(vehicle), orders);
        if (orders.contains(WarfareHelm.Order.LAND)) {
            prefab.lands(airports((ServerLevel) vehicle.level(), colony));
        }
        // The hull is a unit of the command view already, and shows this card with its crew.
        return Optional.of(prefab.over(vehicle, controls, Optional.of(new VehicleCrew(vehicle, colony)),
            Visibility.HIDDEN));
    }

    /** A gun position any claim of the colony holds. One an authored facility already works shows that card alone. */
    static Optional<RuntimeFacilities.RuntimeFacility> station(Colony colony, VehicleEntity vehicle) {
        if (colony.claimOf(vehicle.getUUID()).isEmpty()) {
            return Optional.empty();
        }
        Map<String, Control> controls = new LinkedHashMap<>();
        controls.put(WarfareMount.AIM, new WarfareMount(vehicle));
        controls.put(WarfareLaying.TARGET, new WarfareLaying(vehicle));
        if (!(vehicle instanceof MortarEntity)) {
            controls.put(WarfareTrigger.FIRE, new WarfareTrigger(vehicle));
        }
        supply(vehicle, controls);
        boolean authored = DefinedFacilities.of(colony).filter(service -> controls.values().stream()
            .anyMatch(control -> service.binds(control.ref()))).isPresent();
        WarfarePrefabs prefab = new WarfarePrefabs();
        prefab.manned(vehicle);
        return Optional.of(prefab.over(vehicle, controls, Optional.empty(),
            authored ? Visibility.HIDDEN : Visibility.SHOWN));
    }

    private void driven(Vehicles.Airframe airframe, Set<WarfareHelm.Order> orders) {
        // Fixed wing cannot stop over a point: it is sent to circle one, and only lands to stand still.
        boolean fixedWing = airframe == Vehicles.Airframe.FIXED_WING;
        if (fixedWing && orders.contains(WarfareHelm.Order.LOITER)) {
            pick("loiter", "loiter", Card.Pick.GROUND, Items.COMPASS, UNIT + "op.loiter", true);
        } else {
            pick("move", "destination", Card.Pick.GROUND, Items.LEATHER_BOOTS, UNIT + "move", true);
        }
        if (!fixedWing) {
            if (orders.contains(WarfareHelm.Order.ATTACK)) {
                pick("attack", "attack", Card.Pick.ENTITY_OR_POS, Items.IRON_SWORD, UNIT + "attack", true);
            }
            if (orders.contains(WarfareHelm.Order.STOP)) {
                press("stop", "stop", Value.PULSE, Items.BARRIER, UNIT + "stop", Map.of());
            }
        }
        if (orders.contains(WarfareHelm.Order.SPRINT)) {
            press("sprint", "sprint", Value.of(true), Items.SUGAR, UNIT + "op.sprint", Map.of("sprint", Value.of(false)));
            press("sprint_off", "sprint", Value.of(false), Items.SUGAR, UNIT + "op.sprint_off",
                Map.of("sprint", Value.of(true)));
        }
        if (orders.contains(WarfareHelm.Order.DECOY)) {
            press("decoy", "decoy", Value.PULSE, Items.FIREWORK_STAR, UNIT + "op.decoy", Map.of());
        }
        if (orders.contains(WarfareHelm.Order.ALTITUDE)) {
            for (Vehicles.Altitude band : Vehicles.Altitude.values()) {
                String name = band.name().toLowerCase(Locale.ROOT);
                press("altitude_" + name, "altitude", Value.of(band.ordinal()), Items.PHANTOM_MEMBRANE,
                    UNIT + "altitude." + name, Map.of());
            }
        }
    }

    /** Lands at the home airport; with several airports to choose from, the player picks one. */
    private void lands(List<LandingSites.Airport> airports) {
        Value home = new Value.Text(WarfareHelm.HOME);
        var use = new Routine.Use(Routines.MOVE_TO, Map.of("drive", new Value.Text("land"), "target", home));
        if (airports.size() < 2) {
            button("land", use, Items.FEATHER, UNIT + "op.land", Map.of());
            return;
        }
        List<String> options = new ArrayList<>(List.of(WarfareHelm.HOME));
        List<String> names = new ArrayList<>(List.of(""));
        airports.stream().limit(MOST_AIRPORTS).forEach(airport -> {
            options.add(airport.id());
            names.add(airport.name());
        });
        routines.put("land", use);
        card.add(new Card.Element.Choice("target", options, names, List.of(),
            Optional.of(BuiltInRegistries.ITEM.getKey(Items.FEATHER)),
            Optional.of(new Card.Label(UNIT + "op.land", true)), Optional.empty(), Optional.of("land"), Map.of()));
    }

    /** The airports the colony's aircraft may use, looked up at most once a second. */
    private static List<LandingSites.Airport> airports(ServerLevel level, Colony colony) {
        long now = level.getGameTime();
        Known known = AIRPORTS.get(level);
        if (known == null || now - known.at() >= 20 || now < known.at()) {
            known = new Known(now, LandingSites.airports(level));
            AIRPORTS.put(level, known);
        }
        return known.airports().stream()
            .filter(airport -> airport.colony().filter(id -> !id.equals(colony.id())).isEmpty()).toList();
    }

    private record Known(long at, List<LandingSites.Airport> airports) {
    }

    private void manned(VehicleEntity vehicle) {
        pick("aim", WarfareLaying.TARGET, Card.Pick.ENTITY_OR_POS, Items.SPYGLASS, STATION + "aim", true);
        if (vehicle instanceof MortarEntity) {
            // A mortar fires what is dropped into it.
            var shell = new Value.Text(BuiltInRegistries.ITEM.getKey(ModItems.MORTAR_SHELL.get()).toString());
            button("fire", new Routine.Use(Routines.WRITE_SEQUENCE, Map.of("steps", new Value.Sequence(List.of(
                DefinitionCodec.object(Map.of("atTick", Value.of(0), "into", new Value.Text("breech"),
                    "item", shell, "count", Value.of(1))))))), Items.FIRE_CHARGE, STATION + "fire", Map.of());
        } else {
            press("fire", WarfareTrigger.FIRE, Value.PULSE, Items.FIRE_CHARGE, STATION + "fire", Map.of());
        }
    }

    /** A routine that sends what the player picks in the world to a control. */
    private void pick(String routine, String control, Card.Pick pick, Item icon, String label, boolean byDefault) {
        routines.put(routine, new Routine.Use(Routines.MOVE_TO, Map.of("drive", new Value.Text(control))));
        card.add(new Card.Element.Target(routine, pick, Optional.of(BuiltInRegistries.ITEM.getKey(icon)),
            Optional.of(new Card.Label(label, true)), byDefault, Map.of()));
    }

    /** A routine that writes one value to a control. */
    private void press(String routine, String control, Value value, Item icon, String label, Map<String, Value> when) {
        button(routine, new Routine.Use(Routines.WRITE_ALL, Map.of(control, value)), icon, label, when);
    }

    private void button(String routine, Routine.Use use, Item icon, String label, Map<String, Value> when) {
        routines.put(routine, use);
        card.add(new Card.Element.Button(routine, Optional.of(BuiltInRegistries.ITEM.getKey(icon)), when,
            Optional.of(new Card.Label(label, true))));
    }

    private RuntimeFacilities.RuntimeFacility over(VehicleEntity vehicle, Map<String, Control> controls,
            Optional<Crew> crew, Visibility visibility) {
        var seats = WarfareVehicles.provider().seats(vehicle).stream()
            .map(seat -> new Stances.Seat(vehicle.getUUID(), seat.index())).toList();
        return RuntimeFacilities.vehicle(vehicle.getUUID(), "warfare_" + vehicle.getUUID(), vehicle.getDisplayName(),
            WorldSpaces.at(vehicle), controls, List.of(vehicle.getUUID()), seats, crew)
            .operated(routines, new Card(List.of(), card, List.of(), Card.Places.ON_TOP), visibility);
    }

    private static void supply(VehicleEntity vehicle, Map<String, Control> controls) {
        if (vehicle instanceof MortarEntity mortar) {
            controls.put("breech", new WarfareBreech(mortar));
        } else if (vehicle.getContainerSize() > 0) {
            controls.put("ammo", new WarfareAmmo(vehicle));
        }
    }
}
