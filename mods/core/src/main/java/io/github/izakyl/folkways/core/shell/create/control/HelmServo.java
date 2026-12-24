package io.github.izakyl.folkways.core.shell.create.control;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.DefinitionCodec;
import io.github.izakyl.folkways.core.facility.api.Post;
import io.github.izakyl.folkways.core.facility.api.Posts;
import io.github.izakyl.folkways.core.facility.api.control.ControlRef;
import io.github.izakyl.folkways.core.facility.api.control.Reading;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.solve.control.AirshipPilot.Target;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.joml.Vector3d;

/** The physics controller takes a world-space setpoint. A facility script decides what to track. */
final class HelmServo {
    static final String PART = "setpoint";
    private static final Map<Typewriter, Session> ACTIVE = new HashMap<>();

    private HelmServo() {
    }

    static void install() {
        Controls.register(ResourceLocation.parse("folkways_core:setpoint"), Controls.SPECIFIC, (level, at) ->
            at.realm() instanceof Realm.Frame && level.getBlockEntity(at.block(level)) instanceof Typewriter hub
                && !hub.points().isEmpty() ? List.of(new Setpoint(at)) : List.of());
        NeoForge.EVENT_BUS.addListener(HelmServo::tick);
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                update(level, true);
            }
        });
    }

    private record Setpoint(WorldPos anchor) implements Signal {
        @Override
        public String part() {
            return PART;
        }

        @Override
        public SignalType type() {
            return SignalType.DATA;
        }

        @Override
        public Optional<String> check(Value value) {
            try {
                var fields = DefinitionCodec.fields(value);
                if (fields.isEmpty()) {
                    return Optional.empty();
                }
                boolean velocity = fields.containsKey("velocity");
                if (fields.size() == 2 && fields.get("yaw") instanceof Value.Real
                        && fields.get(velocity ? "velocity" : "position") instanceof Value.Vector vector
                        && vector.values().size() == 3) {
                    return Optional.empty();
                }
            } catch (IllegalArgumentException malformed) {
                return Optional.of("expected a setpoint object");
            }
            return Optional.of("expected position or velocity [x,y,z] and yaw, or {} to release");
        }

        @Override
        public Map<String, Reading> readings() {
            return Map.of("pose", level -> {
                if (!(level.getBlockEntity(anchor.block(level)) instanceof Typewriter hub)
                        || !(Sable.HELPER.getContaining(level, hub.getBlockPos()) instanceof ServerSubLevel ship)) {
                    return Optional.empty();
                }
                var pose = ship.logicalPose();
                var position = pose.position();
                var forward = hub.getBlockState().getValue(TypewriterBlock.FACING).getOpposite().getNormal();
                var nose = pose.orientation().transform(new Vector3d(forward.getX(), forward.getY(), forward.getZ()));
                var destination = Optional.ofNullable(ACTIVE.get(hub)).flatMap(session -> session.flight.destination())
                    .orElseGet(() -> new Vec3(position.x(), position.y(), position.z()));
                return Optional.of(DefinitionCodec.object(Map.of(
                    "position", Value.of(position.x(), position.y(), position.z()),
                    "yaw", Value.of(Math.toDegrees(Math.atan2(-nose.x, nose.z))),
                    "destination", Value.of(destination.x, destination.y, destination.z))));
            });
        }

        @Override
        public boolean direct() {
            return false;
        }

        @Override
        public Optional<Stances> stance(ServerLevel level) {
            return Optional.empty();
        }

        @Override
        public boolean admits(Mob writer) {
            return writer != null && Bodies.of(writer).isPresent();
        }

        @Override
        public Write write(ServerLevel level, Mob writer, Value value) {
            if (!admits(writer) || check(value).isPresent() || !valid(level)
                    || !(level.getBlockEntity(anchor.block(level)) instanceof Typewriter helm)) {
                return Write.REFUSED;
            }
            var service = Bodies.of(writer).flatMap(body -> body.colonyId())
                .flatMap(id -> Colonies.of(level.getServer(), id)).flatMap(DefinedFacilities::of).orElse(null);
            var post = HubPosts.post(level, helm).orElse(null);
            if (service == null || !service.binds(ref()) || post == null) {
                return Write.REFUSED;
            }
            Posts posts = service.posts();
            var worker = posts.occupant(level, post).filter(who -> who.body() == writer).orElse(null);
            if (worker == null) {
                return Write.REFUSED;
            }
            Session current = ACTIVE.get(helm);
            var fields = DefinitionCodec.fields(value);
            if (fields.isEmpty()) {
                if (current != null) {
                    ACTIVE.remove(helm);
                    current.release();
                }
                return Write.WRITTEN;
            }
            HelmFlight flight = current == null ? HelmFlight.survey(level, helm) : current.flight();
            if (flight == null || current == null && (!flight.ready()
                    || ACTIVE.values().stream().anyMatch(other -> other.flight.ship == flight.ship))) {
                return Write.REFUSED;
            }
            boolean velocity = fields.containsKey("velocity");
            var axes = ((Value.Vector) fields.get(velocity ? "velocity" : "position")).values();
            Vec3 point = new Vec3(axes.get(0), axes.get(1), axes.get(2));
            Target target = new Target(point, velocity, ((Value.Real) fields.get("yaw")).value());
            if (!target.velocity() && (point.y < level.getMinBuildHeight() || point.y >= level.getMaxBuildHeight()
                    || !level.getWorldBorder().isWithinBounds(point.x, point.z))) {
                return Write.REFUSED;
            }
            if (current == null) {
                if (!flight.take(level, worker)) {
                    return Write.REFUSED;
                }
                ACTIVE.put(helm, new Session(flight, service, ref(), post, writer,
                    posts.request(post.key()), posts.engage(post.key())));
            }
            flight.aim(target);
            return Write.WRITTEN;
        }
    }

    private record Session(HelmFlight flight, DefinedFacilities service, ControlRef control, Post post, Mob pilot,
                           Runnable dismiss, Runnable landed) {
        void release() {
            flight.release();
            dismiss.run();
            landed.run();
        }
    }

    private static void tick(LevelTickEvent.Post event) {
        // A frozen level stops its machines, which a flight would read as drives that have failed.
        if (event.getLevel() instanceof ServerLevel level && level.tickRateManager().runsNormally()) {
            update(level, false);
        }
    }

    private static void update(ServerLevel level, boolean unloading) {
        ACTIVE.entrySet().removeIf(entry -> {
            Typewriter helm = entry.getKey();
            if (helm.getLevel() != level) {
                return false;
            }
            Session session = entry.getValue();
            if (!unloading && session.service.binds(session.control)
                    && session.service.posts().occupant(level, session.post).filter(w -> w.body() == session.pilot).isPresent()
                    && session.flight.tick()) {
                return false;
            }
            session.release();
            return true;
        });
    }
}
