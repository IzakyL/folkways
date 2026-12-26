package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Lot;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Rect;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

public record District(UUID id, ResourceLocation kind, ResourceLocation dimension, CompoundTag knobs, long seed,
        Set<SurfaceCell> cells, DistrictPlan plan, int planVersion, SurfaceAtlas atlas, Map<Cell, Terrain> terrain,
        Map<String, Filing> filed, boolean print, boolean maintenance) {

    /** Original surface and the solid bed beneath it (equal on dry ground). */
    public record Terrain(int top, int bed) {

        public boolean wet() {
            return bed < top;
        }
    }

    public Terrain terrainAt(ServerLevel level, Cell cell) {
        Terrain saved = terrain.get(cell);
        return saved == null ? survey(level, cell) : saved;
    }

    public BlockPos stance(ServerLevel level, Cell cell) {
        return new BlockPos(cell.x(), terrainAt(level, cell).top(), cell.z());
    }

    public static Terrain survey(ServerLevel level, Cell cell) {
        int top = SiteGround.groundY(level, cell.x(), cell.z());
        int bed = top;
        while (bed > level.getMinBuildHeight()
                && !level.getFluidState(new BlockPos(cell.x(), bed - 1, cell.z())).isEmpty()) {
            bed--;
        }
        return new Terrain(top, bed);
    }

    public record Filing(UUID order, Optional<BlockPos> street) {
    }

    public District {
        knobs = knobs.copy();
        cells = Set.copyOf(cells);
        terrain = Map.copyOf(terrain);
        filed = Map.copyOf(filed);
    }

    public District filing(Map<String, Filing> additions) {
        Map<String, Filing> next = new HashMap<>(filed);
        next.putAll(additions);
        return new District(id, kind, dimension, knobs, seed, cells, plan, planVersion, atlas, terrain, next,
            print, maintenance);
    }

    public District realization(boolean print, boolean maintenance) {
        return new District(id, kind, dimension, knobs, seed, cells, plan, planVersion, atlas, terrain, filed,
            print, maintenance);
    }

    public District withoutOrder(UUID order) {
        Map<String, Filing> next = new HashMap<>(filed);
        next.values().removeIf(filing -> filing.order().equals(order));
        return new District(id, kind, dimension, knobs, seed, cells, plan, planVersion, atlas, terrain, next,
            print, maintenance);
    }

    @Override
    public CompoundTag knobs() {
        return knobs.copy();
    }

    public CompoundTag save() {
        return Writer.of().uuid("id", id).id("kind", kind).id("dimension", dimension)
            .children("filed", filed.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList(), entry -> {
                var writer = Writer.of().string("key", entry.getKey()).uuid("order", entry.getValue().order());
                entry.getValue().street().ifPresent(at -> writer.blockPos("street", at));
                return writer.tag();
            })
            .intArray("terrain", terrain.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .flatMapToInt(entry -> java.util.stream.IntStream.of(entry.getKey().x(), entry.getKey().z(),
                    entry.getValue().top(), entry.getValue().bed())).toArray())
            .blob("atlas", atlas.save()).blob("knobs", knobs).longValue("seed", seed).intArray("cells", packSurfaces(cells))
            .integer("planVersion", planVersion).flag("print", print).flag("maintenance", maintenance)
            .intArray("streets", pack(plan.streets()))
            .intArray("connections", pack(plan.connections()))
            .children("crossings", plan.crossings().entrySet().stream()
                .sorted(Map.Entry.comparingByKey()).toList(), crossing -> Writer.of()
                .integer("x", crossing.getKey().x()).integer("z", crossing.getKey().z())
                .string("pattern", crossing.getValue()).tag())
            .children("lots", plan.lots(), lot -> Writer.of()
                .intArray("rect", new int[]{lot.rect().x(), lot.rect().z(), lot.rect().width(), lot.rect().depth()})
                .string("facing", lot.facing().getName()).string("role", lot.role())
                .longValue("seed", lot.seed()).string("normal", lot.normal().getName())
                .intArray("anchors", packSurfaces(lot.anchors())).flag("local", lot.local()).tag()).tag();
    }

    public static District load(Reader reader) {
        int[] survey = reader.intArray("terrain").orElseThrow();
        Map<Cell, Terrain> terrain = new HashMap<>();
        for (int i = 0; i < survey.length; i += 4) {
            terrain.put(new Cell(survey[i], survey[i + 1]), new Terrain(survey[i + 2], survey[i + 3]));
        }
        return new District(reader.uuid("id").orElseThrow(), reader.id("kind").orElseThrow(),
            reader.id("dimension").orElseThrow(), reader.blob("knobs").orElseThrow(),
            reader.longValue("seed").orElseThrow(), unpackSurfaces(reader, "cells"),
            new DistrictPlan(unpack(reader, "streets"), reader.children("lots").stream().map(lot -> {
                int[] rect = lot.intArray("rect").orElseThrow();
                return new Lot(new Rect(rect[0], rect[1], rect[2], rect[3]),
                    Direction.byName(lot.string("facing").orElseThrow()), lot.string("role").orElseThrow(),
                    lot.longValue("seed").orElseThrow(), Direction.byName(lot.string("normal").orElseThrow()),
                    unpackSurfaces(lot, "anchors"), lot.flag("local").orElseThrow());
            }).toList(), unpack(reader, "connections"), reader.children("crossings").stream()
                .collect(Collectors.toUnmodifiableMap(crossing -> new Cell(crossing.integer("x").orElseThrow(),
                    crossing.integer("z").orElseThrow()), crossing -> crossing.string("pattern").orElseThrow()))),
            reader.integer("planVersion").orElseThrow(),
            SurfaceAtlas.load(Reader.of(reader.blob("atlas").orElseThrow())), terrain,
            reader.children("filed").stream().collect(Collectors.toUnmodifiableMap(
                entry -> entry.string("key").orElseThrow(), entry -> new Filing(entry.uuid("order").orElseThrow(),
                    entry.blockPos("street")))), reader.flag("print").orElse(false),
            reader.flag("maintenance").orElse(true));
    }

    public Set<Cell> floorCells() {
        return cells.stream().filter(cell -> cell.face() == Direction.UP).map(SurfaceCell::column)
            .collect(Collectors.toUnmodifiableSet());
    }

    public static int[] packSurfaces(Set<SurfaceCell> cells) {
        return new TreeSet<>(cells).stream().flatMapToInt(cell -> java.util.stream.IntStream.of(
            cell.x(), cell.block().getY(), cell.z(), cell.face().get3DDataValue())).toArray();
    }

    static Set<SurfaceCell> unpackSurfaces(Reader reader, String key) {
        int[] data = reader.intArray(key).orElseThrow();
        return java.util.stream.IntStream.range(0, data.length / 4).mapToObj(i -> new SurfaceCell(
            new net.minecraft.core.BlockPos(data[i * 4], data[i * 4 + 1], data[i * 4 + 2]),
            Direction.from3DDataValue(data[i * 4 + 3]))).collect(Collectors.toUnmodifiableSet());
    }

    static int[] pack(Set<Cell> cells) {
        return new TreeSet<>(cells).stream().flatMapToInt(cell -> java.util.stream.IntStream.of(cell.x(), cell.z()))
            .toArray();
    }

    static Set<Cell> unpack(Reader reader, String name) {
        int[] data = reader.intArray(name).orElseThrow();
        return java.util.stream.IntStream.range(0, data.length / 2)
            .mapToObj(i -> new Cell(data[i * 2], data[i * 2 + 1])).collect(Collectors.toUnmodifiableSet());
    }
}
