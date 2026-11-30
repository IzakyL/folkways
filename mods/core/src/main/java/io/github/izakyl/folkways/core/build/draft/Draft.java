package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.work.api.Joint;
import io.github.izakyl.folkways.core.work.api.UnloadedBlock;
import io.github.izakyl.folkways.core.world.api.StructurePayload;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public record Draft(Extent extent, List<Cell> cells, List<Joint> joints, List<UnloadedBlock> unloaded) {

    public Draft {
        Objects.requireNonNull(extent, "extent");
        cells = List.copyOf(cells);
        joints = List.copyOf(joints);
        unloaded = List.copyOf(unloaded);
    }

    public Draft(Extent extent, List<Cell> cells, List<Joint> joints) {
        this(extent, cells, joints, List.of());
    }

    public Draft(Extent extent, List<Cell> cells) {
        this(extent, cells, List.of());
    }

    public record Cell(BlockPos offset, BlockState state, Source source, StructurePayload payload) {

        public Cell {
            offset = offset.immutable();
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(payload, "payload");
        }

        public Cell(BlockPos offset, BlockState state, Source source) {
            this(offset, state, source, StructurePayload.EMPTY);
        }

        public Cell(BlockPos offset, BlockState state) {
            this(offset, state, Source.NONE);
        }
    }

    public record Source(String path, String role, List<String> labels) {

        public static final Source NONE = new Source("", "", List.of());

        public Source {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(role, "role");
            labels = List.copyOf(labels);
        }
    }
}
