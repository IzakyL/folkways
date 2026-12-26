package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/** Ground destinations for the hull's existing native controller. */
public record WarfareDrive(VehicleEntity vehicle) implements DriverSignal {

    static final ResourceLocation ID = PlatformIds.parse("folkways_core:warfare/drive");

    /** The controls of the hulls in this cell that are written from the driver's seat. */
    static List<Signal> at(ServerLevel level, WorldPos cell) {
        if (!cell.in(level)) {
            return List.of();
        }
        List<Signal> found = new ArrayList<>();
        for (VehicleEntity vehicle : level.getEntitiesOfClass(VehicleEntity.class, new AABB(cell.block(level)),
                vehicle -> !WarfareMount.emplacement(vehicle) && WorldSpaces.at(vehicle).equals(cell))) {
            found.add(new WarfareDrive(vehicle));
            found.addAll(WarfareHelm.of(vehicle));
        }
        return found;
    }

    @Override
    public String part() {
        return "destination/" + vehicle.getUUID();
    }

    @Override
    public SignalType type() {
        return SignalType.BLOCK_POSITION;
    }

    @Override
    public Travel travel(ServerLevel level, Value destination) {
        return toward(Vehicles.Action.MOVE, destination);
    }

    @Override
    public Write write(ServerLevel level, Mob writer, Value value) {
        if (writer == null || !enter(writer)) {
            return Write.REFUSED;
        }
        BlockPos cell = Value.blockPosition(value).orElse(null);
        if (!valid(level) || cell == null) {
            return Write.REFUSED;
        }
        WorldPos destination = anchor().at(cell);
        if (WorldSpaces.world(level, destination)
            .filter(pos -> level.hasChunkAt(BlockPos.containing(pos))).isEmpty()) {
            return Write.REFUSED;
        }
        return WarfareVehicles.provider().destination(vehicle, destination).accepted() ? Write.WRITTEN : Write.REFUSED;
    }
}
