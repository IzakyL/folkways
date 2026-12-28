package io.github.izakyl.folkways.vanilla.warfare;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Post;
import io.github.izakyl.folkways.core.facility.api.control.ControlRef;
import io.github.izakyl.folkways.core.shell.warfare.VehicleBoarding;
import io.github.izakyl.folkways.core.shell.warfare.VehicleController;
import io.github.izakyl.folkways.core.shell.warfare.VehicleSeats;
import io.github.izakyl.folkways.core.shell.warfare.WarfareAmmo;
import io.github.izakyl.folkways.core.shell.warfare.WarfareDrive;
import io.github.izakyl.folkways.core.shell.warfare.WarfareMount;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.WorkEffort;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

/**
 * A native seat: a crew post, or a berth a passenger rides in. With a resident given, the approach is chosen for it
 * and only it may take the seat; without one, any resident the post admits walks to the seat's own footings.
 */
final class VehiclePost implements Post.Station {
    private final VehicleEntity vehicle;
    private final int seat;
    private final boolean crew;
    private final BooleanSupplier wanted;
    private final UUID assigned;
    private final Stances approach;
    private final boolean reachable;
    private boolean seatUnavailable;
    private long waitingSince = -1;

    VehiclePost(VehicleEntity vehicle, int seat, Mob body, boolean crew, BooleanSupplier wanted) {
        this.vehicle = vehicle;
        this.seat = seat;
        this.crew = crew;
        this.wanted = wanted;
        assigned = body == null ? null : body.getUUID();
        boolean aboard = body != null && VehicleSeats.holds(vehicle, body);
        var destination = body == null || aboard ? Optional.<BlockPos>empty()
            : VehicleBoarding.footing(vehicle, body);
        reachable = body == null || aboard || destination.isPresent();
        approach = body == null ? null : aboard ? Stances.WHEREVER
            : Stances.at(vehicle.level(), destination.orElse(vehicle.blockPosition()));
    }

    Post post(ServerLevel level) {
        return post(level, new Post.Demand(Post.Staffing.STANDING, Urge.Priority.CONTROL, false));
    }

    /** The post as the facility sees it while a boarding order fills it: open to its routines, offered to no one else. */
    Post ordered(ServerLevel level) {
        return post(level, new Post.Demand(Post.Staffing.ON_DEMAND, Urge.Priority.CONTROL, true));
    }

    private Post post(ServerLevel level, Post.Demand demand) {
        var stance = new Stances.Seat(vehicle.getUUID(), seat);
        return new Post(VehicleSeats.postKey(vehicle, seat),
            new WorkSite.AtSeat(vehicle.getUUID(), seat, WorldSpaces.at(vehicle)), stance,
            ref -> crew && Controls.resolve(level, ref)
                .filter(control -> control.entityId().filter(vehicle.getUUID()::equals).isPresent())
                .filter(control -> control instanceof WarfareAmmo
                    || control.stance(level).filter(stance::equals).isPresent()).isPresent(),
            demand,
            crew ? Optional.of(Vocations.required(WarfareCrew.CREW)) : Optional.empty(), this);
    }

    @Override
    public void describe(NodeSpec.Builder spec) {
        spec.effort(new WorkEffort.PerTick(1.0D / 20.0D));
    }

    @Override
    public Stances approach(Post post) {
        return approach == null ? post.stance() : approach;
    }

    @Override
    public Optional<UUID> worker() {
        return Optional.ofNullable(assigned);
    }

    @Override
    public boolean directTravel() {
        return true;
    }

    @Override
    public boolean dismountOnRelease() {
        return false;
    }

    @Override
    public boolean admits(Mob body) {
        return assigned == null || body.getUUID().equals(assigned);
    }

    boolean demanded(ServerLevel level) {
        return reachable && vehicle.level() == level && !vehicle.isRemoved() && !vehicle.isWreck()
            && wanted.getAsBoolean();
    }

    @Override
    public Post.Boarding board(ServerLevel level, Post post, Mob body) {
        if (present(level, post, body)) {
            return Post.Boarding.SEATED;
        }
        // Duty navigation brings the assigned resident to the boarding approach.
        if (body.isPassenger() || vehicle.getLocked() || vehicle.getNthEntity(seat) != null
                || !WorldSpaces.at(body).sameRealm(WorldSpaces.at(vehicle))) {
            return giveUp();
        }
        if (waitingSince < 0) {
            waitingSince = level.getGameTime();
        }
        if (level.getGameTime() - waitingSince >= 100) {
            return giveUp();
        }
        if (!body.startRiding(vehicle)) {
            return Post.Boarding.WAITING;
        }
        if (vehicle.getSeatIndex(body) != seat && !vehicle.changeSeat(body, seat)) {
            body.stopRiding();
            return giveUp();
        }
        body.setTarget(null);
        return Post.Boarding.SEATED;
    }

    private Post.Boarding giveUp() {
        seatUnavailable = true;
        if (assigned != null) {
            WarfareCrew.unpick(assigned, vehicle, seat);
        }
        return Post.Boarding.REFUSED;
    }

    @Override
    public boolean present(ServerLevel level, Post post, Mob body) {
        return vehicle.getSeatIndex(body) == seat && VehicleSeats.holds(vehicle, body);
    }

    @Override
    public boolean atStoppingPoint(ServerLevel level, Post post, Mob body) {
        return vehicle.isRemoved() || VehicleController.atRest(vehicle) && VehicleController.of(vehicle).routeFinished();
    }

    @Override
    public Set<ControlRef> retainedControls() {
        return crew && seat == 0 && !WarfareMount.emplacement(vehicle) ? Set.of(new WarfareDrive(vehicle).ref()) : Set.of();
    }

    @Override
    public Outcome finish(Worker worker, boolean staffed, boolean demanded) {
        return seatUnavailable ? Outcome.failed(LaborRefusal.NO_WAY_THERE) : Outcome.done();
    }
}
