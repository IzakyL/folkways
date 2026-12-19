package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.GameBounds;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.work.api.BlockData;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.Recourse;
import io.github.izakyl.folkways.core.work.api.SchematicPrinter;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// Sparse repairs use the builder's shots and inputs, with a stricter guard against replacing player changes.
public final class MaintenanceOrders {
    private MaintenanceOrders() {
    }

    /** Freezes a baseline through the same printer used when a blueprint is confirmed. */
    public static Map<BlockPos, BlockState> resolve(ServerLevel level, Map<BlockPos, BlockState> source) {
        if (source.isEmpty()) {
            return Map.of();
        }
        BlockPos corner = source.keySet().stream().reduce(GameBounds::min).orElseThrow();
        List<BlueprintBlock> cells = source.entrySet().stream()
            .filter(entry -> SchematicPrinter.partner(entry.getValue(), entry.getKey())
                .map(source::containsKey).orElse(true))
            .map(entry -> new BlueprintBlock(entry.getKey().subtract(corner), entry.getValue(), BlockData.EMPTY))
            .toList();
        if (cells.isEmpty()) {
            return Map.of();
        }
        BlueprintVolume volume = BlueprintVolume.around(cells.stream().map(BlueprintBlock::offset).toList())
            .orElseThrow(() -> new IllegalArgumentException("baseline exceeds the schematic printer's bounds"));
        Blueprint printed = new Blueprint(UUID.randomUUID(), "maintenance", cells, volume, level.getGameTime())
            .confirm(level);
        Map<BlockPos, BlockState> resolved = new LinkedHashMap<>();
        printed.blocks().forEach(cell -> resolved.put(cell.offset().offset(corner), cell.state()));
        return Collections.unmodifiableMap(resolved);
    }

    public static boolean buildingAt(Colony colony, ServerLevel level, WorldPos at) {
        return colony.service(BuildContent.ID, BuildPresence.class)
            .map(presence -> presence.buildingAt(level, at)).orElse(false);
    }

    public static List<Node> missing(ServerLevel level, Map<WorldPos, BlockState> baseline,
        ResourceLocation owner, Vocation vocation, ResourceLocation doing, BooleanSupplier enabled,
        Predicate<WorldPos> available, RefusalKind conflict, BiConsumer<Node, Ending> ended) {
        return missing(level, baseline, owner, vocation, doing, enabled, available, conflict, ended, null);
    }

    public static List<Node> missing(ServerLevel level, Map<WorldPos, BlockState> baseline,
        ResourceLocation owner, Vocation vocation, ResourceLocation doing, BooleanSupplier enabled,
        Predicate<WorldPos> available, RefusalKind conflict, BiConsumer<Node, Ending> ended, UUID building) {
        Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
        Map<BlockPos, WorldPos> addresses = new LinkedHashMap<>();
        baseline.forEach((at, state) -> {
            if (at.in(level)) {
                BlockPos pos = at.block(level);
                cells.put(pos, state);
                addresses.put(pos, at);
            }
        });
        Function<BlockPos, BlockState> target = pos -> cells.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        List<Node> nodes = new ArrayList<>();
        Set<BlockPos> handled = new HashSet<>();
        for (BlockPos at : cells.keySet()) {
            if (handled.contains(at) || SchematicPrinter.partner(cells.get(at), at)
                .filter(part -> !cells.containsKey(part)).isPresent()) {
                continue;
            }
            if (building != null && cells.get(at).isAir()) {
                if (!level.isLoaded(at)) {
                    continue;
                }
                BlockState standing = level.getBlockState(at);
                if (standing.isAir() || standing.hasBlockEntity()
                    || SchematicPrinter.partner(standing, at).isPresent()) {
                    continue;
                }
                Optional<Stances> stances = Stances.of(level, Reach.workableCells(level, at));
                if (stances.isPresent()) {
                    WorldPos address = addresses.get(at);
                    BuildJob job = new BuildJob(BuildJob.Kind.STRIP, address, stances.get(),
                        Map.of(address, standing), Map.of(address, cells.get(at)));
                    nodes.add(repair(level, job, owner, vocation, doing, enabled, available, conflict, ended, building));
                }
                continue;
            }
            Optional<SchematicPrinter.Launch> shot = SchematicPrinter.adapter().launch(target, at);
            if (shot.isEmpty() || !cells.keySet().containsAll(shot.get().produces())) {
                continue;
            }
            SchematicPrinter.Launch launch = shot.get();
            handled.addAll(launch.produces());
            // A partial multi-block has no independent cannon shot; report it rather than resetting its other half.
            if (launch.produces().stream().anyMatch(pos -> !level.isLoaded(pos)
                || !replaceable(level.getBlockState(pos), building))) {
                continue;
            }
            Optional<Stances> stances = Stances.of(level, Reach.workableCells(level, at).stream()
                .filter(pos -> !launch.produces().contains(pos))
                .toList());
            Optional<List<Need>> quote = SchematicPlacement.costs(level, launch, target, pos -> BlockData.EMPTY);
            if (stances.isEmpty() || quote.isEmpty()) {
                continue;
            }
            Map<WorldPos, BlockState> before = new LinkedHashMap<>();
            Map<WorldPos, BlockState> after = new LinkedHashMap<>();
            launch.produces().forEach(pos -> {
                before.put(addresses.get(pos), level.getBlockState(pos));
                after.put(addresses.get(pos), target.apply(pos));
            });
            BuildJob job = new BuildJob(BuildJob.Kind.LAY, addresses.get(at), stances.get(), before, after,
                List.of(), quote.get(), Map.of(), after.keySet());
            nodes.add(repair(level, job, owner, vocation, doing, enabled, available, conflict, ended, building));
        }
        return List.copyOf(nodes);
    }

    private static boolean replaceable(BlockState state, UUID building) {
        return state.isAir() || building != null && !state.hasBlockEntity();
    }

    private static Node repair(ServerLevel level, BuildJob job, ResourceLocation owner, Vocation vocation,
            ResourceLocation doing, BooleanSupplier enabled, Predicate<WorldPos> available, RefusalKind conflict,
            BiConsumer<Node, Ending> ended, UUID building) {
        LayNode lay = new LayNode(job, (node, how) -> {
        });
        if (building != null) {
            lay.allowRepair(pos -> Facilities.protecting(level, pos).isEmpty());
        }
        NodeSpec original = lay.spec();
        NodeSpec spec = new NodeSpec(original.id(), owner, original.site(), original.stances(), original.needs(),
            original.gives(), original.leaves(), original.tools(), original.workload(), original.effort(),
            original.pace(), Optional.of(vocation), original.gesture(), original.focus(), original.estimate(),
            doing, original.about(), original.subject(), original.facility());
        return new Node() {
            @Override
            public NodeSpec spec() {
                return spec;
            }

            @Override
            public Readiness readiness(ServerLevel world) {
                return Readiness.of(enabled.getAsBoolean() && lay.readiness(world).isReady()
                    && job.after().keySet().stream().allMatch(available));
            }

            @Override
            public Outcome commit(ServerLevel world, Worker who) {
                if (!readiness(world).isReady()) {
                    return Outcome.failed(BuildRefusal.CELL_NOT_LOADED);
                }
                if (job.after().entrySet().stream().allMatch(cell ->
                    world.getBlockState(cell.getKey().block(world)) == cell.getValue())) {
                    return new Outcome.Done(List.of(), List.of(), Optional.empty(), who.supplied());
                }
                if (job.after().keySet().stream().anyMatch(cell -> !Facilities.protecting(world, cell.block(world)).isEmpty())) {
                    return Outcome.failed(BuildRefusal.PROTECTED_FACILITY);
                }
                if (job.after().keySet().stream().anyMatch(cell -> {
                    BlockState standing = world.getBlockState(cell.block(world));
                    return building == null ? !standing.isAir()
                        : !standing.equals(job.before().get(cell)) && !standing.isAir();
                })) {
                    return Outcome.failed(conflict);
                }
                return lay.commit(world, who);
            }

            @Override
            public void ended(ServerLevel world, Ending how) {
                ended.accept(this, how);
            }

            @Override
            public Recourse failing(ServerLevel world, RefusalKind why) {
                return Recourse.waitFor(100);
            }
        };
    }
}
