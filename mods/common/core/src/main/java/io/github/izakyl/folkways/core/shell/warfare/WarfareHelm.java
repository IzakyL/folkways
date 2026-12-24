package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import io.github.izakyl.folkways.core.combat.api.Targets;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.facility.api.control.Reading;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * What a hull does besides driving to a {@link WarfareDrive destination}, one control for each thing this hull can do:
 * <ul>
 *   <li>{@code attack}: an entity's UUID to attack, or a block position to advance on while fighting;</li>
 *   <li>{@code stop} and {@code decoy}: pulses;</li>
 *   <li>{@code land}: the id of the airport to land at, or {@value #HOME} for the one it belongs to;</li>
 *   <li>{@code loiter}: the block position to circle;</li>
 *   <li>{@code altitude}: the height band, 0 low, 1 cruise, 2 high;</li>
 *   <li>{@code sprint}: whether the engine runs at its boosted power.</li>
 * </ul>
 */
public record WarfareHelm(VehicleEntity vehicle, Order order) implements DriverSignal {

    /** The airport a hull belongs to, wherever that is. */
    public static final String HOME = "home";

    public enum Order {
        ATTACK(Vehicles.Action.ATTACK, SignalType.DATA),
        STOP(Vehicles.Action.STOP, SignalType.PULSE),
        LOITER(Vehicles.Action.LOITER, SignalType.BLOCK_POSITION),
        LAND(Vehicles.Action.LAND, SignalType.DATA),
        // Every aircraft that can circle holds a height band.
        ALTITUDE(Vehicles.Action.LOITER, new SignalType.Real(0, Vehicles.Altitude.values().length - 1, 1)),
        SPRINT(Vehicles.Action.SPRINT, SignalType.BOOL),
        DECOY(Vehicles.Action.DECOY, SignalType.PULSE);

        private final Vehicles.Action needs;
        private final SignalType type;

        Order(Vehicles.Action needs, SignalType type) {
            this.needs = needs;
            this.type = type;
        }

        /** The name the hull's facility gives the control. */
        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The orders this hull's capabilities allow. */
    static List<WarfareHelm> of(VehicleEntity vehicle) {
        if (!WarfareVehicles.provider().accepts(vehicle)) {
            return List.of();
        }
        var actions = WarfareVehicles.provider().capabilities(vehicle).actions();
        return Arrays.stream(Order.values()).filter(order -> actions.contains(order.needs))
            .map(order -> new WarfareHelm(vehicle, order)).toList();
    }

    @Override
    public String part() {
        return order.key() + "/" + vehicle.getUUID();
    }

    @Override
    public SignalType type() {
        return order.type;
    }

    @Override
    public Optional<String> check(Value value) {
        if (order == Order.LAND) {
            return value instanceof Value.Text airport && !airport.value().isBlank() ? Optional.empty()
                : Optional.of("expected an airport id or \"" + HOME + "\"");
        }
        if (order != Order.ATTACK) {
            return type().check(value);
        }
        return target(value).isPresent() || Value.blockPosition(value).isPresent() ? Optional.empty()
            : Optional.of("expected an entity UUID or a block position");
    }

    /** The entity a value names, for a control that takes one or a block position. */
    static Optional<UUID> target(Value value) {
        if (value instanceof Value.Text text) {
            try {
                return Optional.of(UUID.fromString(text.value()));
            } catch (IllegalArgumentException invalid) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<Reading> feedback() {
        return switch (order) {
            case ALTITUDE -> Optional.of(level -> Optional.of(Value.of(Vehicles.altitude(vehicle).ordinal())));
            case SPRINT -> Optional.of(level -> Optional.of(Value.of(VehicleController.of(vehicle).sprinting())));
            default -> Optional.empty();
        };
    }

    @Override
    public Travel travel(ServerLevel level, Value destination) {
        return switch (order) {
            case ATTACK -> toward(Vehicles.Action.ATTACK_MOVE, destination);
            case LOITER -> toward(Vehicles.Action.LOITER, destination);
            default -> Travel.ARRIVED;
        };
    }

    @Override
    public Write write(ServerLevel level, Mob writer, Value value) {
        if (writer == null || !enter(writer) || !valid(level) || check(value).isPresent()) {
            return Write.REFUSED;
        }
        return switch (order) {
            case ATTACK -> target(value).isPresent() ? attack(level, writer, target(value).get())
                : give(Vehicles.Action.ATTACK_MOVE, value);
            case LOITER -> give(Vehicles.Action.LOITER, value);
            case STOP -> give(Vehicles.Action.STOP);
            case LAND -> give(new Vehicles.Order(Vehicles.Action.LAND, List.of(), -1, Optional.empty(),
                Optional.of(((Value.Text) value).value()).filter(airport -> !airport.equals(HOME))));
            case DECOY -> give(Vehicles.Action.DECOY);
            case ALTITUDE -> {
                Vehicles.altitude(vehicle, Vehicles.Altitude.values()[(int) Math.round(((Value.Real) value).value())]);
                yield Write.WRITTEN;
            }
            case SPRINT -> ((Value.Bool) value).on() == VehicleController.of(vehicle).sprinting() ? Write.WRITTEN
                : give(Vehicles.Action.SPRINT);
        };
    }

    private Write attack(ServerLevel level, Mob writer, UUID id) {
        Entity target = level.getEntity(id);
        return target == null || !Targets.explicitlyAttackable(target, writer, writer) ? Write.REFUSED
            : give(new Vehicles.Order(Vehicles.Action.ATTACK, List.of(), -1, Optional.of(id), Optional.empty()));
    }

    private Write give(Vehicles.Action action, Value cell) {
        BlockPos at = Value.blockPosition(cell).orElseThrow();
        WorldPos destination = anchor().at(at);
        return give(new Vehicles.Order(action, List.of(destination), -1, Optional.empty(), Optional.empty()));
    }

    private Write give(Vehicles.Action action) {
        return give(new Vehicles.Order(action, List.of(), -1, Optional.empty(), Optional.empty()));
    }

    private Write give(Vehicles.Order next) {
        return WarfareVehicles.provider().order(vehicle, next).accepted() ? Write.WRITTEN : Write.REFUSED;
    }
}
