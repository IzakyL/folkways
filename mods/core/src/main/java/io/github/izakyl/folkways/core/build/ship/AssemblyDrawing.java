package io.github.izakyl.folkways.core.build.ship;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.build.Marks;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Rotation;

/** Assembly intent and its position relative to the blueprint's corner, with compiled cell marks. */
public record AssemblyDrawing(ShipAssembly assembly, BlockPos origin, Marks marks) {
    public static final String TAG = "folkways_assembly";

    public AssemblyDrawing {
        origin = origin.immutable();
    }

    public CompoundTag save() {
        return Writer.of().blob("assembly", assembly.save()).blockPos("origin", origin)
            .blob("marks", marks.save()).tag();
    }

    public static AssemblyDrawing load(Reader reader) {
        return new AssemblyDrawing(ShipAssembly.load(reader.blob("assembly").orElseThrow()),
            reader.blockPos("origin").orElseThrow(), Marks.load(reader.child("marks").orElseThrow()));
    }

    public AssemblyDrawing rotated(Rotation rotation, BlockPos corner) {
        var rooms = assembly.rooms().stream().map(room -> new ShipAssembly.Room(room.id(), room.pattern(),
            room.knobs(), room.origin().rotate(rotation), rotation.getRotated(room.rotation()))).toList();
        Map<String, List<BlockPos>> turned = new LinkedHashMap<>();
        marks.cells().forEach((label, cells) -> turned.put(label,
            cells.stream().map(at -> at.rotate(rotation).subtract(corner)).toList()));
        return new AssemblyDrawing(new ShipAssembly(rooms, assembly.joins(),
            assembly.nets().stream().map(net -> net.rotated(rotation)).toList()),
            origin.rotate(rotation).subtract(corner), new Marks(turned));
    }
}
