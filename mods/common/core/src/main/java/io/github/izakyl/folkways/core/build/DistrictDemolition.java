package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.api.Demolition.Result;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** A right of way takes the building as a whole, but keeps its footing for the new drawing. */
public final class DistrictDemolition {

    public static final DistrictDemolition EMPTY = new DistrictDemolition(Map.of(), Set.of(), List.of());

    private record Removal(Building building, Set<BlockPos> cells) {
    }

    private final Map<SurfaceCell, SurfaceCell> projected;
    private final Set<Cell> conflicts;
    private final List<Removal> removals;

    private DistrictDemolition(Map<SurfaceCell, SurfaceCell> projected, Set<Cell> conflicts, List<Removal> removals) {
        this.projected = projected;
        this.conflicts = conflicts;
        this.removals = removals;
    }

    public static DistrictDemolition plan(ServerLevel level, Colony colony, Set<SurfaceCell> brush) {
        Map<SurfaceCell, SurfaceCell> projected = new HashMap<>();
        Set<Cell> conflicts = new HashSet<>();
        List<Removal> removals = new ArrayList<>();
        for (Building building : Buildings.all(colony)) {
            if (!building.anchor().in(level) || building.cells().isEmpty()) {
                continue;
            }
            String role = building.settings().getString("district:role");
            // The ways already there are met at crossings, not treated as houses. A terrace is the footing itself.
            boolean way = Set.of("strand", "street", "surface_street").contains(role);
            if (role.equals("terrace")) {
                continue;
            }
            Map<Cell, Integer> feet = new HashMap<>();
            for (BlockPos at : building.marks().cells().getOrDefault("district:ground", List.of())) {
                feet.merge(column(at), at.getY(), Math::min);
            }
            if (feet.isEmpty()) {
                int base = building.cells().stream().mapToInt(BlockPos::getY).min().orElseThrow();
                building.cells().forEach(at -> feet.put(column(at), base));
            }
            // The ground marks cover the whole lot, including yard outside the building.
            Set<Cell> footprint = new HashSet<>();
            building.cells().forEach(at -> footprint.add(column(at)));
            feet.keySet().retainAll(footprint);
            int top = building.cells().stream().mapToInt(BlockPos::getY).max().orElseThrow();
            boolean struck = false;
            for (SurfaceCell surface : brush) {
                Integer foot = feet.get(surface.column());
                if (foot != null && surface.block().getY() >= foot - 1 && surface.block().getY() <= top) {
                    var floor = new SurfaceCell(surface.block().atY(foot - 1), Direction.UP);
                    projected.merge(surface, floor, (one, other) ->
                        one.block().getY() <= other.block().getY() ? one : other);
                    if (!way) {
                        conflicts.add(surface.column());
                        struck = true;
                    }
                }
            }
            if (struck) {
                Set<BlockPos> cells = new HashSet<>();
                for (BlockPos at : building.cells()) {
                    if (at.getY() >= feet.getOrDefault(column(at), building.anchor().cell().getY())) {
                        cells.add(at);
                    }
                }
                removals.add(new Removal(building, cells));
            }
        }
        return new DistrictDemolition(projected, Set.copyOf(conflicts), removals);
    }

    private static Cell column(BlockPos at) {
        return new Cell(at.getX(), at.getZ());
    }

    public SurfaceCell project(SurfaceCell cell) {
        return projected.getOrDefault(cell, cell);
    }

    public Set<SurfaceCell> project(Set<SurfaceCell> brush) {
        Set<SurfaceCell> result = new HashSet<>();
        brush.forEach(surface -> result.add(project(surface)));
        return result;
    }

    public Set<Cell> conflicts() {
        return conflicts;
    }

    public boolean removesLot(UUID district, String lot) {
        return removals.stream().anyMatch(removal -> {
            var settings = removal.building().settings();
            return settings.getString("district:id").equals(district.toString())
                && settings.getString("district:lot").equals(lot);
        });
    }

    static CompoundTag placed(CompoundTag settings, Blueprint blueprint) {
        CompoundTag result = settings.copy();
        Map<BlockState, List<Long>> byState = new HashMap<>();
        for (BlueprintBlock block : blueprint.blocks()) {
            if (!block.state().isAir()) {
                byState.computeIfAbsent(block.state(), state -> new ArrayList<>()).add(block.offset().asLong());
            }
        }
        ListTag blocks = new ListTag();
        byState.forEach((state, positions) -> {
            CompoundTag entry = new CompoundTag();
            entry.put("state", NbtUtils.writeBlockState(state));
            entry.putLongArray("positions", positions.stream().mapToLong(Long::longValue).toArray());
            blocks.add(entry);
        });
        result.put("district:placed", blocks);
        return result;
    }

    private static Map<BlockPos, BlockState> placed(ServerLevel level, Building building) {
        Map<BlockPos, BlockState> result = new HashMap<>();
        for (var tag : building.settings().getList("district:placed", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) tag;
            BlockState state = NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK),
                entry.getCompound("state"));
            for (long position : entry.getLongArray("positions")) {
                result.put(building.anchor().cell().offset(BlockPos.of(position)), state);
            }
        }
        return result;
    }

    public static Result demolish(Colony colony, ServerLevel level, UUID id, boolean print) {
        if (!level.getServer().isSameThread()) {
            throw new IllegalStateException("Buildings are demolished on the server thread");
        }
        Building building = Colonies.of(level.getServer(), colony.id()).filter(current -> current == colony)
            .flatMap(current -> Buildings.all(current).stream().filter(record -> record.id().equals(id)).findFirst())
            .orElse(null);
        if (building == null) {
            return Result.UNKNOWN_BUILDING;
        }
        if (!building.anchor().in(level.dimension())) {
            return Result.WRONG_DIMENSION;
        }
        Set<BlockPos> cells = new HashSet<>(building.cells());
        for (Colony owner : Colonies.all(level.getServer())) {
            for (Building other : Buildings.all(owner)) {
                if (other != building && other.anchor().sameRealm(building.anchor())) {
                    other.cells().forEach(cells::remove);
                }
            }
        }
        Removal removal = new Removal(building, cells);
        if (!loaded(level, removal)) {
            return Result.UNLOADED;
        }
        Set<BlockPos> matching = matching(level, removal);
        if (matching.isEmpty()) {
            return Result.NO_MATCHING_BLOCKS;
        }
        if (!remove(level, colony, building, matching, print, id)) {
            return Result.ORDER_REFUSED;
        }
        return print ? Result.REMOVED : Result.QUEUED;
    }

    public boolean apply(ServerLevel level, Colony colony, boolean print, UUID district) {
        for (Removal removal : removals) {
            if (!loaded(level, removal)) {
                return false;
            }
        }
        for (Removal removal : removals) {
            if (!remove(level, colony, removal.building(), matching(level, removal), print, district)) {
                return false;
            }
        }
        return true;
    }

    private static boolean loaded(ServerLevel level, Removal removal) {
        return removal.cells().stream().allMatch(level::hasChunkAt);
    }

    private static Set<BlockPos> matching(ServerLevel level, Removal removal) {
        Map<BlockPos, BlockState> expected = placed(level, removal.building());
        Set<BlockPos> matching = new HashSet<>();
        for (BlockPos at : removal.cells()) {
            if (level.getBlockState(at).equals(expected.get(at))) {
                matching.add(at);
            }
        }
        return matching;
    }

    private static boolean remove(ServerLevel level, Colony colony, Building building, Set<BlockPos> matching,
            boolean print, UUID source) {
        if (!print && !matching.isEmpty() && !BuildOrders.demolish(colony, level, matching, source)) {
            return false;
        }
        Buildings.delete(colony, building);
        if (print) {
            ChangeCauses.resident(() -> {
                for (BlockPos at : matching) {
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                return null;
            });
        }
        return true;
    }
}
