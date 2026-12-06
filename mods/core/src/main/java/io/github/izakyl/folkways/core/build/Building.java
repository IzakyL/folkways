package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.ship.AssemblyDrawing;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

public record Building(UUID id, String source, CompoundTag settings, String name, WorldPos anchor,
        Direction facing, List<BlockPos> cells, Marks marks, long builtAt, List<Entry> ledger, List<String> problems,
        Optional<BuildingScriptSnapshot> script)
        implements Scope.BuildingExtent {

    public Building {
        ledger = List.copyOf(ledger);
        problems = List.copyOf(problems);
        settings = settings.copy();
        cells = cells.stream().map(BlockPos::immutable).toList();
    }

    public Building(UUID id, String source, CompoundTag settings, String name, WorldPos anchor,
            Direction facing, List<BlockPos> cells, Marks marks, long builtAt) {
        this(id, source, settings, name, anchor, facing, cells, marks, builtAt, List.of(), List.of(), Optional.empty());
    }

    public Optional<AssemblyDrawing> assembly() {
        return Reader.of(settings).child(AssemblyDrawing.TAG)
            .map(AssemblyDrawing::load);
    }

    public Building withLedger(List<Entry> entries, List<String> issues) {
        return new Building(id, source, settings, name, anchor, facing, cells, marks, builtAt, entries, issues, script);
    }

    Building withScript(BuildingScriptSnapshot snapshot) {
        return new Building(id, source, settings, name, anchor, facing, cells, marks, builtAt, ledger, problems,
            Optional.of(snapshot));
    }

    /** The cells where the level keeps them: a ship's at its storage, empty when its realm is not in the level. */
    public Optional<List<BlockPos>> stored(Level level) {
        return WorldSpaces.storage(level, anchor.at(BlockPos.ZERO)).map(origin -> anchor.realm() instanceof Realm.Frame
            ? cells.stream().map(origin::offset).toList() : cells);
    }

    @Override
    public List<BlockPos> writableCells() {
        var ground = marks.cells().getOrDefault("district:ground", List.of());
        if (ground.isEmpty()) {
            return List.of();
        }
        int low = Math.min(ground.stream().mapToInt(BlockPos::getY).min().orElseThrow() - 1,
            cells.stream().mapToInt(BlockPos::getY).min().orElse(anchor.cell().getY()) - 1);
        int high = Math.max(ground.stream().mapToInt(BlockPos::getY).max().orElseThrow() + 2,
            cells.stream().mapToInt(BlockPos::getY).max().orElse(anchor.cell().getY()) + 1);
        return ground.stream().flatMap(at -> IntStream.rangeClosed(low, high)
            .mapToObj(at::atY)).toList();
    }

    public record Entry(String path, JsonElement before, JsonElement after) {

        CompoundTag save() {
            CompoundTag values = new CompoundTag();
            values.putByteArray("before", before.toString().getBytes(StandardCharsets.UTF_8));
            values.putByteArray("after", after.toString().getBytes(StandardCharsets.UTF_8));
            return Writer.of().string("path", path).blob("values", values).tag();
        }

        static Entry load(Reader reader) {
            var values = reader.blob("values").orElseThrow();
            return new Entry(reader.string("path").orElseThrow(),
                JsonParser.parseString(new String(values.getByteArray("before"), StandardCharsets.UTF_8)),
                JsonParser.parseString(new String(values.getByteArray("after"), StandardCharsets.UTF_8)));
        }
    }

    public CompoundTag save() {
        var writer = Writer.of()
            .uuid("id", id)
            .string("source", source)
            .blob("settings", settings.copy())
            .string("name", name)
            .blob("anchor", anchor.save())
            .string("facing", facing.getName())
            .blob("marks", marks.save())
            .children("ledger", ledger, Entry::save)
            .children("problems", problems, problem -> Writer.of().string("reason", problem).tag())
            .longValue("builtAt", builtAt);
        writer.tag().putLongArray("cells", cells.stream().mapToLong(BlockPos::asLong).toArray());
        script.ifPresent(snapshot -> writer.blob("script", snapshot.save()));
        return writer.tag();
    }

    public static Optional<Building> load(Reader reader) {
        var id = reader.uuid("id");
        var source = reader.string("source");
        var name = reader.string("name");
        var anchor = reader.child("anchor").flatMap(WorldPos::load);
        var facing = reader.string("facing").map(Direction::byName);
        var builtAt = reader.longValue("builtAt");
        if (id.isEmpty() || source.isEmpty() || name.isEmpty() || anchor.isEmpty()
                || facing.isEmpty() || builtAt.isEmpty()) {
            return Optional.empty();
        }
        List<BlockPos> cells = Arrays.stream(reader.longArray("cells").orElseGet(() -> new long[0])).mapToObj(BlockPos::of).toList();
        return Optional.of(new Building(id.get(), source.get(), reader.blob("settings").orElseGet(CompoundTag::new),
            name.get(), anchor.get(), facing.get(), cells,
            reader.child("marks").map(Marks::load).orElse(Marks.EMPTY), builtAt.get(),
            reader.children("ledger").stream().map(Entry::load).toList(),
            reader.children("problems").stream().map(entry -> entry.string("reason").orElseThrow()).toList(),
            reader.child("script").map(BuildingScriptSnapshot::load)));
    }
}
