package io.github.izakyl.folkways.core.solve.api;

import java.util.List;
import java.util.Optional;
import net.minecraft.world.phys.Vec3;

import static io.github.izakyl.folkways.core.solve.api.SolverVectors.game;
import static io.github.izakyl.folkways.core.solve.api.SolverVectors.vector;

/** Constant-coefficient flight in free space, with linear motion within each tick. */
public final class Ballistics {

    public static final int MAX_TICKS = FlightPath.MAX_TICKS;

    private Ballistics() {
    }

    /** Speed in blocks/tick, downward gravity in blocks/tick², and velocity retained per tick in [0, 1]. */
    public record Model(double speed, double gravity, double retention) implements FlightPath.Model {
        public Model {
            if (!Double.isFinite(speed) || speed <= 0 || !Double.isFinite(gravity) || gravity < 0
                || !(retention >= 0 && retention <= 1)) {
                throw new IllegalArgumentException("Invalid flight model");
            }
        }
    }

    /** Angles in degrees. Yaw zero faces +Z and positive yaw turns toward -X. Positive pitch rises. */
    public record Aim(double yaw, double pitch) implements FlightPath.Direction {
        public Aim {
            if (!Double.isFinite(yaw) || !(pitch >= -90 && pitch <= 90)) {
                throw new IllegalArgumentException("Invalid aim");
            }
        }
    }

    public record Shot(Aim aim, double ticks) {
    }

    public record Landing(Vec3 point, double ticks) {
    }

    /**
     * Returns the lowest and highest distinct elevations reachable within MAX_TICKS, ordered by pitch.
     * A single elevation uses its earliest arrival. A target at the origin is reached at tick zero.
     * Each crossing is bracketed to at most 2^-48 tick (subject to double precision).
     * Elevations within 1e-9 degree are treated as a single direction.
     */
    public static List<Shot> solve(Model model, Vec3 target) {
        return FlightPath.solve(model, vector(target)).stream()
            .map(hit -> new Shot(new Aim(hit.aim().yaw(), hit.aim().pitch()), hit.ticks()))
            .toList();
    }

    /** Relative position along a free-flight trajectory at a specified (possibly fractional) tick. */
    public static Vec3 position(Model model, Aim aim, double ticks) {
        return game(FlightPath.position(model, aim, ticks));
    }

    /** First descending crossing of the plane at relative height, within MAX_TICKS. */
    public static Optional<Landing> land(Model model, Aim aim, double height) {
        return FlightPath.land(model, aim, height).map(hit -> new Landing(game(hit.point()), hit.ticks()));
    }
}
