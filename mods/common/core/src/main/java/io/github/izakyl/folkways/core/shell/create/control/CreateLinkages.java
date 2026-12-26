package io.github.izakyl.folkways.core.shell.create.control;

import com.simibubi.create.Create;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.DirectionalShaftHalvesBlockEntity;
import com.simibubi.create.content.kinetics.chainDrive.ChainDriveBlock;
import com.simibubi.create.content.kinetics.chainDrive.ChainGearshiftBlockEntity;
import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkage;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkages;
import io.github.izakyl.folkways.core.facility.api.linkage.Tables;
import io.github.izakyl.folkways.core.facility.api.linkage.WorldGrid;
import io.github.izakyl.folkways.core.shell.create.actuator.mixin.RotationPropagatorAccess;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class CreateLinkages {
    private CreateLinkages() {
    }

    public static void install() {
        Linkages.register(PlatformIds.parse("create:kinetics_and_links"), CreateLinkages::describe);
    }

    private static String id(KineticBlockEntity block) {
        return BuiltInRegistries.BLOCK.getKey(block.getBlockState().getBlock()).toString();
    }

    private static Optional<Linkage.Element> describe(ServerLevel level, BlockPos pos, BlockPos incoming) {
        var state = level.getBlockState(pos);
        var entity = level.getBlockEntity(pos);
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (id.equals("offroad:wheel_mount") && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction face = Direction.getNearest(incoming.getX() - pos.getX(), incoming.getY() - pos.getY(),
                incoming.getZ() - pos.getZ());
            Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            var effect = face == Direction.UP ? Linkage.Effect.wheel_brake
                : face == facing.getClockWise() ? Linkage.Effect.wheel_steer_left
                : face == facing.getCounterClockWise() ? Linkage.Effect.wheel_steer_right : null;
            return Optional.of(effect == null ? Linkage.Element.empty()
                : new Linkage.Element(List.of(), List.of(new Linkage.Sink(pos, effect, Tables.identity())),
                    List.of(), Linkage.Merge.MAX));
        }
        if (id.equals("folkways_core:anonymous_typewriter") || id.equals("folkways_core:control_terminal")) {
            return Optional.of(Linkage.Element.empty());
        }
        if (entity instanceof RedstoneLinkBlockEntity link) {
            return Optional.of(wireless(level, pos, incoming, link));
        }
        if (!(entity instanceof KineticBlockEntity kinetic)) {
            return Optional.empty();
        }
        if (!controlled(id)) {
            // A kinetic mechanism does not necessarily read redstone at all.
            return Optional.of(Linkage.Element.empty());
        }
        var element = new Kinetics(level, kinetic).scan();
        return Optional.of(new Linkage.Element(element.outputs(), element.sinks(), element.problems(),
            Linkage.Merge.MAX, WorldGrid.potentialSources(level, pos)));
    }

    private static Linkage.Element wireless(ServerLevel level, BlockPos pos, BlockPos incoming,
            RedstoneLinkBlockEntity link) {
        LinkBehaviour behavior = link.getBehaviour(LinkBehaviour.TYPE);
        if (behavior == null || behavior.getNetworkKey().both(frequency -> frequency.getStack().isEmpty())) {
            return new Linkage.Element(List.of(), List.of(),
                List.of(new Linkage.Problem(pos, Linkage.Reason.UNKNOWN_ELEMENT)));
        }
        var network = Create.REDSTONE_LINK_NETWORK_HANDLER.getNetworkOf(level, behavior);
        List<Linkage.Port> ports = new ArrayList<>();
        List<BlockPos> inputs = new ArrayList<>();
        if (behavior.isListening()) {
            if (incoming != null && level.isLoaded(incoming)
                    && level.getBlockEntity(incoming) instanceof RedstoneLinkBlockEntity) {
                ports.addAll(WorldGrid.neighbors(level, pos, incoming, Tables.identity()));
                for (var peer : network) {
                    if (!peer.isListening() && !peer.getLocation().equals(incoming)
                            && RedstoneLinkNetworkHandler.withinRange(behavior, peer)) {
                        inputs.add(peer.getLocation());
                    }
                }
            }
        } else {
            inputs.addAll(WorldGrid.potentialSources(level, pos));
            for (var peer : network) {
                if (peer.isListening() && RedstoneLinkNetworkHandler.withinRange(behavior, peer)) {
                    ports.add(new Linkage.Port(peer.getLocation(), Tables.identity()));
                }
            }
        }
        return new Linkage.Element(ports, List.of(), List.of(), Linkage.Merge.MAX, inputs);
    }

    private static boolean controlled(String id) {
        return switch (id) {
            case "create:adjustable_chain_gearshift", "create:gearshift", "create:clutch",
                "simulated:analog_transmission" -> true;
            default -> false;
        };
    }

    private static final class Kinetics {
        private final ServerLevel level;
        private final KineticBlockEntity start;
        private KineticBlockEntity output;
        private final List<Linkage.Sink> sinks = new ArrayList<>();
        private final List<Linkage.Problem> problems = new ArrayList<>();

        Kinetics(ServerLevel level, KineticBlockEntity start) {
            this.level = level;
            this.start = start;
            this.output = start;
        }

        Linkage.Element scan() {
            BlockPos source = start.source;
            if (id(start).equals("simulated:analog_transmission")) {
                return scanAnalog();
            }
            if (source == null) {
                problems.add(new Linkage.Problem(start.getBlockPos(), Linkage.Reason.UNPOWERED_KINETIC_INPUT));
                return new Linkage.Element(List.of(), sinks, problems);
            }
            if (!level.isLoaded(source)) {
                problems.add(new Linkage.Problem(source, Linkage.Reason.UNLOADED));
                return new Linkage.Element(List.of(), sinks, problems);
            }
            if (!WorldPos.of(level, source).sameRealm(WorldPos.of(level, start.getBlockPos()))) {
                problems.add(new Linkage.Problem(source, Linkage.Reason.CROSSES_REALM));
                return new Linkage.Element(List.of(), sinks, problems);
            }
            if (start.getTheoreticalSpeed() == 0) {
                problems.add(new Linkage.Problem(start.getBlockPos(), Linkage.Reason.UNPOWERED_KINETIC_INPUT));
            }
            walk(start, source, Tables.of(i -> 1), new LinkedHashSet<>());
            return new Linkage.Element(List.of(), sinks, problems, Linkage.Merge.UNKNOWN);
        }

        private Linkage.Element scanAnalog() {
            // Simulated exposes the cogwheel output as a second KineticBlockEntity at the
            // same cell. Use its public accessor only when that registry block is present.
            try {
                Object extra = start.getClass().getMethod("getExtraKinetics").invoke(start);
                if (extra instanceof KineticBlockEntity kinetic) {
                    output = kinetic;
                } else {
                    throw new ReflectiveOperationException("Analog transmission has no kinetic output");
                }
            } catch (ReflectiveOperationException failure) {
                problems.add(new Linkage.Problem(start.getBlockPos(), Linkage.Reason.UNKNOWN_ELEMENT));
                return new Linkage.Element(List.of(), sinks, problems);
            }
            BlockPos pos = start.getBlockPos();
            if (start.source != null && start.source.equals(output.getBlockPos())
                    || output.source != null && !output.source.equals(pos)) {
                problems.add(new Linkage.Problem(pos, Linkage.Reason.UNKNOWN_MERGE));
                return new Linkage.Element(List.of(), sinks, problems);
            }
            if (!start.hasSource()) {
                problems.add(new Linkage.Problem(pos, Linkage.Reason.UNPOWERED_KINETIC_INPUT));
            }
            walk(output, pos, Tables.analogTransmission(), new LinkedHashSet<>());
            return new Linkage.Element(List.of(), sinks, problems);
        }

        private List<KineticBlockEntity> neighbors(KineticBlockEntity block) {
            List<KineticBlockEntity> found = new ArrayList<>();
            for (BlockPos pos : RotationPropagatorAccess.folkways$neighbours(block)) {
                if (!level.isLoaded(pos)) {
                    problems.add(new Linkage.Problem(pos, Linkage.Reason.UNLOADED));
                    continue;
                }
                KineticBlockEntity other = RotationPropagatorAccess.folkways$connected(block, pos);
                if (other == null && block == start && level.getBlockEntity(pos) instanceof KineticBlockEntity candidate
                        && shaft(block, candidate)) {
                    // A powered clutch has no live edge, but its open and closed states are known.
                    other = candidate;
                }
                if (other == null || other == block) {
                    continue;
                }
                if (!WorldPos.of(level, pos).sameRealm(WorldPos.of(level, start.getBlockPos()))) {
                    problems.add(new Linkage.Problem(pos, Linkage.Reason.CROSSES_REALM));
                    continue;
                }
                found.add(other);
            }
            return found;
        }

        private boolean shaft(KineticBlockEntity a, KineticBlockEntity b) {
            BlockPos delta = b.getBlockPos().subtract(a.getBlockPos());
            if (delta.distManhattan(BlockPos.ZERO) != 1) {
                return false;
            }
            Direction side = Direction.getNearest(delta.getX(), delta.getY(), delta.getZ());
            return a.getBlockState().getBlock() instanceof IRotate first
                && b.getBlockState().getBlock() instanceof IRotate second
                && first.hasShaftTowards(level, a.getBlockPos(), a.getBlockState(), side)
                && second.hasShaftTowards(level, b.getBlockPos(), b.getBlockState(), side.getOpposite());
        }

        private void walk(KineticBlockEntity block, BlockPos incoming, double[] table, Set<BlockPos> path) {
            BlockPos pos = block.getBlockPos();
            if (!path.add(pos)) {
                problems.add(new Linkage.Problem(pos, Linkage.Reason.LOOP));
                return;
            }
            if (block != output && (controlled(id(block)) || block.isSource()
                    || block.source != null && !incoming.equals(block.source))) {
                problems.add(new Linkage.Problem(pos, Linkage.Reason.UNKNOWN_MERGE));
                path.remove(pos);
                return;
            }
            if (block != output && (id(block).equals("create:rotation_speed_controller")
                    || id(block).equals("create:sequenced_gearshift"))) {
                problems.add(new Linkage.Problem(pos, Linkage.Reason.UNKNOWN_ELEMENT));
                path.remove(pos);
                return;
            }
            List<KineticBlockEntity> outputs = neighbors(block).stream()
                .filter(next -> !next.getBlockPos().equals(incoming)).toList();
            boolean consumer = id(block).contains("propeller") || id(block).equals("create:flywheel");
            if ((outputs.isEmpty() || consumer) && block != output) {
                sinks.add(new Linkage.Sink(pos, Linkage.Effect.rpm_scale, table));
            }
            for (KineticBlockEntity next : outputs) {
                double[] factor = factor(block, incoming, next);
                if (factor == null) {
                    problems.add(new Linkage.Problem(next.getBlockPos(), Linkage.Reason.UNKNOWN_ELEMENT));
                } else {
                    walk(next, pos, Tables.of(i -> table[i] * factor[i]), path);
                }
            }
            path.remove(pos);
        }

        private double[] factor(KineticBlockEntity from, BlockPos incoming, KineticBlockEntity to) {
            float nativeRatio = RotationPropagatorAccess.folkways$modifier(from, to);
            if (from != start || output != start) {
                // The native ratio of an unpowered split shaft depends on a source face
                // Create does not know yet. Never silently assume a ratio for that case.
                if (nativeRatio == 0 || from != output && from instanceof DirectionalShaftHalvesBlockEntity
                        && !from.hasSource() || to instanceof DirectionalShaftHalvesBlockEntity && !to.hasSource()) {
                    return null;
                }
                return Tables.of(i -> nativeRatio);
            }
            return switch (id(from)) {
                case "create:adjustable_chain_gearshift" -> {
                    boolean chainOutput = !shaft(from, to) && to.getBlockState().getBlock() instanceof ChainDriveBlock;
                    boolean chainInput = level.getBlockEntity(incoming) instanceof KineticBlockEntity input
                        && input.getBlockState().getBlock() instanceof ChainDriveBlock && !shaft(from, input);
                    // Create divides by the gearshift modifier when driving its chain end,
                    // then multiplies when leaving it. Shaft-to-shaft is unaffected.
                    double base = chainOutput && from instanceof ChainGearshiftBlockEntity gearshift
                        ? nativeRatio / gearshift.getModifier() : nativeRatio;
                    double[] control = chainInput == chainOutput ? Tables.of(i -> 1)
                        : Tables.chainGearshift(chainInput);
                    yield Tables.of(i -> base * control[i]);
                }
                case "create:gearshift" -> Tables.of(i -> i == 0 ? 1 : -1);
                case "create:clutch" -> Tables.of(i -> i == 0 ? 1 : 0);
                default -> null;
            };
        }
    }
}
