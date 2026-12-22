package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.build.draft.Draft;
import io.github.izakyl.folkways.core.facility.api.Controls;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Named cells, relative to the blueprint origin until the building is completed. */
public record Marks(Map<String, List<BlockPos>> cells) {

    public static final Marks EMPTY = new Marks(Map.of());

    public Marks {
        Map<String, List<BlockPos>> kept = new LinkedHashMap<>();
        cells.forEach((key, positions) -> kept.put(key, positions.stream().map(BlockPos::immutable).toList()));
        cells = Map.copyOf(kept);
    }

    public static Marks of(Draft draft) {
        Map<String, List<BlockPos>> marked = new LinkedHashMap<>();
        for (Draft.Cell cell : draft.cells()) {
            Draft.Source source = cell.source();
            if (!source.role().isEmpty()) {
                marked.computeIfAbsent("part:" + source.role(), key -> new ArrayList<>()).add(cell.offset());
            }
            for (String label : source.labels()) {
                marked.computeIfAbsent("label:" + label, key -> new ArrayList<>()).add(cell.offset());
            }
        }
        return new Marks(marked);
    }

    /** Entrance cells, in the same coordinate frame as the other marks. */
    public List<BlockPos> entry() {
        return cells.getOrDefault("label:entry", cells.getOrDefault("part:entry", List.of()));
    }

    /** Cells labelled for a signal facility, either explicitly or by the signal adapter's name. */
    public List<BlockPos> stations() {
        return cells.entrySet().stream()
            .filter(mark -> mark.getKey().startsWith("label:"))
            .filter(mark -> mark.getKey().equals("label:facility")
                || Controls.signalLabel(mark.getKey().substring("label:".length())))
            .flatMap(mark -> mark.getValue().stream()).distinct().toList();
    }

    public Marks moved(BlockPos origin) {
        Map<String, List<BlockPos>> moved = new LinkedHashMap<>();
        cells.forEach((key, positions) -> moved.put(key, positions.stream().map(origin::offset).toList()));
        return new Marks(moved);
    }

    public CompoundTag save() {
        Writer writer = Writer.of();
        cells.forEach((key, positions) ->
            writer.children(key, positions, pos -> Writer.of().blockPos("pos", pos).tag()));
        return writer.tag();
    }

    public static Marks load(Reader reader) {
        Map<String, List<BlockPos>> loaded = new LinkedHashMap<>();
        for (String key : reader.keys()) {
            loaded.put(key, reader.children(key).stream().map(cell -> cell.blockPos("pos"))
                .flatMap(Optional::stream).toList());
        }
        return new Marks(loaded);
    }
}
