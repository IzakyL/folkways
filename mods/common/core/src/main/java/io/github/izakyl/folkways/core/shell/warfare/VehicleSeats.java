package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.Posts;
import io.github.izakyl.folkways.core.facility.api.control.PostKey;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;

/**
 * A hull's owning colony and its live seating. Only ownership (and the home airport kept beside it) is saved; who sits
 * where is decided at runtime by posts and leases, and read back from the native seats.
 */
public final class VehicleSeats {
    public static final String CREW = "folkways_core:vehicle_crew";

    private VehicleSeats() {
    }

    public static CompoundTag crew(VehicleEntity vehicle) {
        return PersistentTags.get(vehicle).getCompound(CREW);
    }

    public static Optional<UUID> owner(VehicleEntity vehicle) {
        CompoundTag crew = crew(vehicle);
        return crew.hasUUID("owner") ? Optional.of(crew.getUUID("owner")) : Optional.empty();
    }

    /** The colony takes the hull; a hull another colony owns is left alone. */
    public static void own(VehicleEntity vehicle, UUID colony) {
        if (owner(vehicle).filter(id -> !id.equals(colony)).isPresent()) {
            return;
        }
        CompoundTag crew = crew(vehicle);
        crew.putUUID("owner", colony);
        PersistentTags.get(vehicle).put(CREW, crew);
        WarfareAirfields.get().home(vehicle);
    }

    public static PostKey postKey(VehicleEntity vehicle, int seat) {
        return new PostKey(WarfareVehicles.provider().postSource(), vehicle.getUUID(), Integer.toString(seat));
    }

    /** The resident staffing the crew post at this seat, if one does. */
    public static Optional<Mob> occupant(VehicleEntity vehicle, int seat) {
        if (!(vehicle.level() instanceof ServerLevel level)) {
            return Optional.empty();
        }
        return owner(vehicle).flatMap(id -> Colonies.of(level.getServer(), id)).flatMap(Posts::of)
            .flatMap(posts -> posts.occupant(level, postKey(vehicle, seat), new Stances.Seat(vehicle.getUUID(), seat)))
            .map(Worker::body);
    }

    /** Whether the body, a resident of the owning colony, sits in this seat of a usable hull. */
    public static boolean holds(VehicleEntity vehicle, Body body, int seat) {
        return body.mob().isAlive() && !vehicle.isWreck() && !vehicle.getLocked()
            && body.mob().getVehicle() == vehicle && vehicle.getSeatIndex(body.mob()) == seat
            && owner(vehicle).filter(id -> body.colonyId().filter(id::equals).isPresent()).isPresent();
    }

    public static boolean holds(VehicleEntity vehicle, LivingEntity entity) {
        return Bodies.of(entity).filter(body -> holds(vehicle, body, vehicle.getSeatIndex(entity))).isPresent();
    }

    public static void clear(VehicleEntity vehicle) {
        VehicleGuns.of(vehicle).clearAim();
        PersistentTags.get(vehicle).remove(CREW);
        WarfareVehicles.provider().unpicked(vehicle, -1);
    }
}
