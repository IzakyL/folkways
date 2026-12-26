package io.github.izakyl.folkways.core.shell.create.control;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.eriksonn.aeronautics.config.AeroConfig;
import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.ServerBalloon;
import dev.eriksonn.aeronautics.content.blocks.hot_air.hot_air_burner.HotAirBurnerBlockEntity;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.propeller_bearing.PropellerBearingBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Lease;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkage;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.solve.control.AirshipPilot;
import io.github.izakyl.folkways.core.solve.control.CraftModel;
import io.github.izakyl.folkways.core.solve.control.CraftModel.Wrench;
import io.github.izakyl.folkways.core.solve.control.CraftPhysics;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** A flight owns only the propulsion terminals of one helm. All forces come from the native machinery. */
final class HelmFlight {
    final ServerSubLevel ship;
    AirshipPilot pilot;
    private final List<Drive> drives;
    private double mass;
    private final Typewriter helm;
    private AirshipPilot.Target target;
    private int ticks;
    private final List<Lease> leases = new ArrayList<>();
    private Worker operator;

    private HelmFlight(Typewriter helm, ServerSubLevel ship, List<Drive> drives, Map<Integer, Vec3> liftArms) {
        this.helm = helm;
        this.ship = ship;
        this.drives = drives;
        var tracker = ship.getMassTracker();
        mass = tracker.getMass();
        var facing = helm.getBlockState().getValue(TypewriterBlock.FACING).getOpposite();
        pilot = new AirshipPilot(mass, new Matrix3d(tracker.getInertiaTensor()), Vec3.atLowerCornerOf(facing.getNormal()),
            drives.stream().map(drive -> drive.output).toList(), liftArms);
    }

    static HelmFlight survey(ServerLevel level, Typewriter helm) {
        if (!(Sable.HELPER.getContaining(level, helm.getBlockPos()) instanceof ServerSubLevel ship)
                || ship.isRemoved() || ship.getMassTracker().isInvalid() || !RigidBodyHandle.of(ship).isValid()) {
            return null;
        }
        Vec3 center = CraftModel.vector(ship.getMassTracker().getCenterOfMass());
        double pressure = DimensionPhysicsData.getAirPressure(level, ship.logicalPose().position());
        double gravity = DimensionPhysicsData.getGravity(level, ship.logicalPose().position()).length();
        List<Drive> drives = new ArrayList<>();
        Map<Integer, Vec3> liftArms = new HashMap<>();
        Set<Terminal> used = new HashSet<>();
        var links = Linkage.analyze(level, helm.points());
        for (var link : links.accepted()) {
            if (link.terminals().size() != 1 || !link.effector().sameRealm(WorldPos.of(level, helm.getBlockPos()))) {
                continue;
            }
            BlockEntity part = level.getBlockEntity(link.effector().block(level));
            if (!(level.getBlockEntity(link.terminals().getFirst().block(level)) instanceof Terminal terminal)
                    || !terminal.belongsTo(helm)) {
                return null;
            }
            var state = terminal.getBlockState();
            BlockPos attached = terminal.getBlockPos().relative(state.getValue(TerminalBlock.FACING).getOpposite());
            double[] table = link.table();
            if (part instanceof HotAirBurnerBlockEntity burner && link.effect() == Linkage.Effect.redstone) {
                ServerBalloon balloon = cell(burner);
                if (balloon == null
                        || !attached.equals(burner.getBlockPos()) || table[0] != 0 || table[15] != 15) {
                    return null;
                }
                var amount = burner.getBehaviour(ScrollValueBehaviour.TYPE);
                if (amount == null) {
                    return null;
                }
                double volume = Math.min(amount.getValue(), balloon.getCapacity());
                if (volume <= 0) {
                    return null;
                }
                // The burner sets a gas volume, capped by the envelope before it becomes lift.
                for (int i = 0; i < table.length; i++) {
                    table[i] = Math.min(1, amount.getValue() * table[i] / (15 * volume));
                }
                // Aeronautics applies buoyancy at the gas cell's centre, in world gravity and local air pressure.
                Vec3 arm = balloon.getCenter().subtract(center);
                var world = ship.logicalPose().transformPosition(CraftModel.joml(balloon.getCenter()));
                double lift = volume * burner.getLiftingGasType().getLiftStrength()
                    * DimensionPhysicsData.getAirPressure(level, world);
                liftArms.put(drives.size(), arm);
                Vec3 force = new Vec3(0, gravity * lift, 0);
                drives.add(new Drive(terminal, burner, burner, force, arm, table));
            } else if (part instanceof PropellerBearingBlockEntity prop && link.effect() == Linkage.Effect.rpm_scale) {
                if (!(level.getBlockEntity(attached) instanceof KineticBlockEntity input) || input.getSpeed() == 0
                        || !prop.isRunning() || prop.totalSailPower <= 0 || table[0] == 0 || table[15] != 0) {
                    return null;
                }
                var direction = prop.getBlockDirection();
                double sign = direction.getAxisDirection().getStep() * (prop.getThrustDirectionOption().value == 1 ? -1 : 1);
                var physics = AeroConfig.server().physics;
                double thrust = Math.pow(prop.totalSailPower, 1.5) * physics.propellerBearingThrust.get();
                double airflow = Math.sqrt(prop.totalSailPower) * physics.propellerBearingAirflowMult.get();
                double ratio = table[0];
                double rpm = input.getSpeed() * ratio;
                for (int i = 0; i < table.length; i++) {
                    table[i] /= ratio;
                }
                double magnitude = CraftPhysics.propeller(CraftPhysics.angular(rpm), sign, thrust, airflow, 0, pressure);
                Vec3 force = Vec3.atLowerCornerOf(direction.getNormal()).scale(magnitude);
                drives.add(new Drive(terminal, prop, input, force, prop.getBlockPos().getCenter().subtract(center), table));
            } else {
                continue;
            }
            if (!used.add(terminal) || links.throttle(link.terminals().getFirst()).isEmpty()) {
                return null;
            }
        }
        return drives.isEmpty() ? null : new HelmFlight(helm, ship, drives, liftArms);
    }

    // Aeronautics detaches an unpowered burner. Zero is a normal control output when braking or
    // trimming, so rediscover the envelope before treating a missing heater link as damage.
    private static ServerBalloon cell(HotAirBurnerBlockEntity burner) {
        if (burner.getBalloon() == null) {
            burner.tickBalloonLogic();
        }
        return burner.getBalloon() instanceof ServerBalloon balloon && balloon.getHeaters().size() == 1
            ? balloon : null;
    }

    boolean ready() {
        return pilot.ready(DimensionPhysicsData.getGravity(ship.getLevel(), ship.logicalPose().position()).length());
    }

    CraftModel.State state() {
        var pose = ship.logicalPose();
        Quaterniond orientation = new Quaterniond(pose.orientation());
        return new CraftModel.State(CraftModel.vector(pose.position()), orientation,
            CraftModel.vector(ship.latestLinearVelocity),
            CraftModel.vector(orientation.transformInverse(new Vector3d(RigidBodyHandle.of(ship).getAngularVelocity()))));
    }

    void aim(AirshipPilot.Target target) {
        this.target = target;
    }

    Optional<Vec3> destination() {
        return target == null || target.velocity() ? Optional.empty() : Optional.of(target.value());
    }

    boolean take(ServerLevel level, Worker resident) {
        operator = resident;
        for (Drive drive : drives) {
            var point = WorldPos.of(level, drive.terminal.getBlockPos());
            var signal = Controls.signal(level, point, HubPosts.PART).orElse(null);
            if (signal == null || !signal.admits(resident.body()) || !drive.terminal.staffedBy(resident.body())
                    || Lease.held(signal).isPresent()) {
                release();
                return false;
            }
            var lease = Lease.take(signal, resident);
            if (lease.isEmpty()) {
                release();
                return false;
            }
            leases.add(lease.get());
        }
        return true;
    }

    boolean tick() {
        if (operator == null || leases.stream().anyMatch(lease -> !lease.open())
                || ship.isRemoved() || ship.getMassTracker().isInvalid() || !RigidBodyHandle.of(ship).isValid()
                || helm.isRemoved()
                || Sable.HELPER.getContaining(helm.getLevel(), helm.getBlockPos()) != ship) {
            return false;
        }
        for (Drive drive : drives) {
            if (!drive.valid(helm) || !drive.terminal.staffedBy(operator.body())) {
                return false;
            }
        }
        if (Math.abs(ship.getMassTracker().getMass() - mass) > 1e-6 && !rebalance()) {
            return false;
        }
        Vec3 gravity = CraftModel.vector(DimensionPhysicsData.getGravity(ship.getLevel(), ship.logicalPose().position()));
        var output = pilot.step(state(), target, gravity);
        for (double fraction : output) {
            if (!Double.isFinite(fraction)) {
                return false;
            }
        }
        for (int i = 0; i < drives.size(); i++) {
            drives.get(i).apply(operator, output[i], ticks);
        }
        ticks++;
        return true;
    }

    // Deploying a Create contraption moves blocks off the hull. Keep the destination and leases
    // only if the same drives can trim the new mass, centre of gravity and inertia.
    private boolean rebalance() {
        var next = survey(ship.getLevel(), helm);
        if (next == null || next.drives.size() != drives.size() || !next.ready()) {
            return false;
        }
        for (int i = 0; i < drives.size(); i++) {
            Drive old = drives.get(i);
            Drive drive = next.drives.get(i);
            if (old.terminal != drive.terminal || old.part != drive.part || old.input != drive.input) {
                return false;
            }
            drive.remainder = old.remainder;
        }
        mass = next.mass;
        pilot = next.pilot;
        drives.clear();
        drives.addAll(next.drives);
        return true;
    }

    void release() {
        for (int i = 0; i < leases.size(); i++) {
            Lease lease = leases.get(i);
            Terminal terminal = drives.get(i).terminal;
            if (lease.open() && !terminal.isRemoved() && terminal.belongsTo(helm)) {
                terminal.output(null, 0);
            }
            lease.close();
        }
        leases.clear();
        operator = null;
    }

    private static final class Drive {
        final Terminal terminal;
        final BlockEntity part;
        final BlockEntity input;
        final Wrench output;
        final double[] table;
        double remainder;

        Drive(Terminal terminal, BlockEntity part, BlockEntity input, Vec3 force, Vec3 arm, double[] table) {
            this.terminal = terminal;
            this.part = part;
            this.input = input;
            this.output = new Wrench(force, arm.cross(force));
            this.table = table;
        }

        boolean valid(Typewriter helm) {
            if (terminal.isRemoved() || !terminal.belongsTo(helm) || !helm.connected(terminal.getBlockPos())
                    || part.isRemoved() || input.isRemoved()) {
                return false;
            }
            if (input instanceof KineticBlockEntity kinetic) {
                return kinetic.getSpeed() != 0 && ((PropellerBearingBlockEntity) part).isRunning();
            }
            var burner = (HotAirBurnerBlockEntity) part;
            var balloon = cell(burner);
            var amount = burner.getBehaviour(ScrollValueBehaviour.TYPE);
            return balloon != null && balloon.getCapacity() > 0 && amount != null && amount.getValue() > 0;
        }

        void apply(Worker resident, double fraction, int tick) {
            // A clutch has only two states. Carry the quantization error over successive four-tick windows.
            if (part instanceof PropellerBearingBlockEntity && tick % 4 != 0) {
                return;
            }
            if (part instanceof HotAirBurnerBlockEntity burner && burner.getBalloon() instanceof ServerBalloon balloon) {
                // The native gas volume follows the burner setting over several seconds. Close the
                // loop on actual fill, requesting a one-second response without winding up at the limits.
                double capacity = Math.min(burner.getBehaviour(ScrollValueBehaviour.TYPE).getValue(), balloon.getCapacity());
                double filled = balloon.getTotalFilledVolume() / capacity;
                var gas = burner.getLiftingGasType();
                double lag = fraction > filled ? gas.getFillingTime() : gas.getEmptyingTime();
                fraction = Math.clamp(filled + (fraction - filled) * Math.max(1, lag / 20), 0, 1);
            }
            double wanted = fraction + remainder;
            int best = 0;
            double error = Double.POSITIVE_INFINITY;
            for (int i = 0; i <= 15; i++) {
                double actual = table[i];
                if (Math.abs(wanted - actual) < Math.abs(error)) {
                    error = wanted - actual;
                    best = i;
                }
            }
            remainder = error;
            terminal.output(resident.body(), best);
        }
    }
}
