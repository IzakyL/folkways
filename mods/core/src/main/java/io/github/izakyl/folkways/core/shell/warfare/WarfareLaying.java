package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * A gun position laid on something instead of an angle: an entity's UUID, or a block position. The gun's own shell
 * flight gives the {@link WarfareMount aim}; a target it cannot reach is refused.
 */
public record WarfareLaying(VehicleEntity vehicle) implements Signal {

    public static final String TARGET = "target";

    private WarfareMount mount() {
        return new WarfareMount(vehicle);
    }

    @Override
    public Optional<UUID> entityId() {
        return mount().entityId();
    }

    @Override
    public WorldPos anchor() {
        return mount().anchor();
    }

    @Override
    public String part() {
        return TARGET + "/" + vehicle.getUUID();
    }

    @Override
    public Object leaseKey() {
        return mount().leaseKey();
    }

    @Override
    public SignalType type() {
        return SignalType.DATA;
    }

    @Override
    public Optional<String> check(Value value) {
        return WarfareHelm.target(value).isPresent() || Value.blockPosition(value).isPresent() ? Optional.empty()
            : Optional.of("expected an entity UUID or a block position");
    }

    @Override
    public boolean valid(ServerLevel level) {
        return mount().valid(level);
    }

    @Override
    public Optional<Stances> stance(ServerLevel level) {
        return mount().stance(level);
    }

    @Override
    public boolean enter(Mob writer) {
        return mount().enter(writer);
    }

    @Override
    public Write write(ServerLevel level, Mob writer, Value value) {
        return point(level, value).flatMap(at -> WarfareBallistics.solve(vehicle, at))
            .map(direction -> mount().write(level, writer, WarfareMount.aim(direction))).orElse(Write.REFUSED);
    }

    private Optional<Vec3> point(ServerLevel level, Value value) {
        Optional<UUID> id = WarfareHelm.target(value);
        if (id.isPresent()) {
            return Optional.ofNullable(level.getEntity(id.get())).filter(Entity::isAlive)
                .map(entity -> entity.getBoundingBox().getCenter());
        }
        return Value.blockPosition(value).map(BlockPos::getBottomCenter)
            .filter(at -> level.hasChunkAt(BlockPos.containing(at)));
    }
}
