package io.github.izakyl.folkways.core.state.api;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.UUID;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

@FunctionalInterface
public interface Scope {

    Scope COLONY = affected -> true;

    boolean allows(Affected affected);

    default void check(String path, Affected affected, boolean creation) {
        if (!allows(affected)) {
            throw refused(path, "is outside the building");
        }
    }

    interface BuildingExtent {
        UUID id();

        WorldPos anchor();

        List<BlockPos> cells();

        default List<BlockPos> writableCells() {
            return List.of();
        }
    }

    static Scope building(BuildingExtent building, Set<String> owned) {
        Set<BlockPos> cells = new HashSet<>();
        for (BlockPos cell : building.cells()) {
            BlockPos.betweenClosedStream(cell.offset(-1, -1, -1), cell.offset(1, 1, 1))
                    .map(BlockPos::immutable).forEach(cells::add);
        }
        cells.addAll(building.writableCells());
        var realm = building.anchor().realm();
        var bounds = BoundingBox.encapsulatingPositions(cells);
        return new Scope() {

            @Override
            public boolean allows(Affected affected) {
                return !affected.global() && !affected.extent().elements().isEmpty()
                        && affected.extent().elements().stream().allMatch(element -> {
                            if (element instanceof FacilityExtent.Block block) {
                                return realm.equals(block.pos().realm())
                                    && cells.contains(block.pos().cell());
                            }
                            if (element instanceof FacilityExtent.Box box) {
                                return realm.equals(box.realm()) && bounds.isPresent()
                                    && bounds.get().isInside(box.min())
                                    && bounds.get().isInside(box.max())
                                    && (affected.creation() || BlockPos.betweenClosedStream(box.min(), box.max())
                                            .allMatch(cells::contains));
                            }
                            return false;
                        });
            }

            @Override
            public void check(String path, Affected affected, boolean creation) {
                if (affected.global()) {
                    throw refused(path, "is global");
                }
                boolean newObject = creation || affected.creation();
                if (!allows(new Affected(affected.global(), affected.extent(),
                        newObject && path.startsWith("facilities/")))) {
                    throw refused(path, "is outside the building");
                }
                String[] parts = path.split("/", 3);
                String root = parts.length < 2 ? path : parts[0] + "/" + parts[1];
                if (!newObject && !path.startsWith("blocks/")
                        && !path.startsWith("buildings/" + building.id() + "/") && !owned.contains(root)) {
                    throw refused(path, "is not owned by the building");
                }
            }
        };
    }

    private static OperationRegistry.Refused refused(String path, String reason) {
        String message = "out_of_scope: " + path + " " + reason;
        return new OperationRegistry.Refused(message, "out_of_scope", Component.literal(message));
    }

    /** GLOBAL means the mutation has no building-local spatial ownership. */
    record Affected(boolean global, FacilityExtent extent, boolean creation) {

        public static final Affected GLOBAL = new Affected(true, FacilityExtent.EMPTY, false);

        public Affected(boolean global, FacilityExtent extent) {
            this(global, extent, false);
        }

        public static Affected local(FacilityExtent extent) {
            return new Affected(false, extent);
        }

        public Affected asCreation() {
            return new Affected(global, extent, true);
        }
    }
}
