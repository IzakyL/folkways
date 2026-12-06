package io.github.izakyl.folkways.core.build;

import com.mojang.serialization.JsonOps;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySites;
import io.github.izakyl.folkways.core.script.api.ScriptRuntime;
import io.github.izakyl.folkways.core.script.api.ScriptValues;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.List;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Set;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.starlark.java.annot.Param;
import net.starlark.java.annot.StarlarkBuiltin;
import net.starlark.java.annot.StarlarkMethod;
import net.starlark.java.eval.Dict;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Mutability;
import net.starlark.java.eval.Starlark;
import net.starlark.java.eval.StarlarkInt;
import net.starlark.java.eval.StarlarkList;
import net.starlark.java.eval.StarlarkValue;
import net.starlark.java.eval.Tuple;

@StarlarkBuiltin(name = "building", doc = "A completed building.")
public final class BuildingView implements StarlarkValue {

    private final Building building;
    private final String dim;
    private final Map<BlockPos, BlockState> states;
    private Map<BlockPos, String> delegations = Map.of();

    /** Cells are the building's own, as its realm has them; a ship's are read where the level stores them. */
    public BuildingView(Building building, ServerLevel level) {
        this(building, level.dimension().location().toString(), readings(building, level));
        var kinds = new HashMap<BlockPos, String>();
        for (BlockPos cell : building.cells()) {
            WorldSpaces.storage(level, building.anchor().at(cell)).ifPresent(stored -> {
                if (ColonySites.anchor(level, stored).equals(stored)) {
                    ColonySites.accepting(level, stored)
                        .ifPresent(kind -> kinds.put(cell, kind.id().toString()));
                }
            });
        }
        delegations = Map.copyOf(kinds);
    }

    private static Map<BlockPos, BlockState> readings(Building building, ServerLevel level) {
        Map<BlockPos, BlockState> states = new HashMap<>();
        for (BlockPos cell : building.cells()) {
            WorldSpaces.storage(level, building.anchor().at(cell))
                .ifPresent(stored -> states.putIfAbsent(cell, level.getBlockState(stored)));
        }
        return states;
    }

    BuildingView(Building building, String dim, Map<BlockPos, BlockState> states) {
        this.building = building;
        this.dim = dim;
        this.states = Map.copyOf(states);
    }

    @StarlarkMethod(name = "id", doc = "State path.", structField = true)
    public String id() {
        return "buildings/" + building.id();
    }

    @StarlarkMethod(name = "name", doc = "Building name.", structField = true)
    public String name() {
        return building.name();
    }

    @StarlarkMethod(name = "facing", doc = "Compass direction.", structField = true)
    public String facing() {
        return building.facing().getName();
    }

    @StarlarkMethod(name = "dim", doc = "Dimension.", structField = true)
    public String dim() {
        return dim;
    }

    @StarlarkMethod(name = "realm", doc = "Realm of the cells: the dimension, or frame:<uuid> on a ship.",
        structField = true)
    public String realm() {
        return building.anchor().realm().key();
    }

    @StarlarkMethod(name = "structure", doc = "Ship the building stands in, or None.", structField = true,
        allowReturnNones = true)
    public Object structure() {
        return building.anchor().realm() instanceof Realm.Frame(java.util.UUID id) ? id.toString() : Starlark.NONE;
    }

    @StarlarkMethod(name = "cells", doc = "Cells in the realm's own coordinates.", structField = true)
    public StarlarkList<Tuple> cells() {
        return tuples(building.cells());
    }

    @StarlarkMethod(name = "lot", doc = "District lot or segment ground cells.", structField = true)
    public StarlarkList<Tuple> lot() {
        return tuples(building.marks().cells().getOrDefault("district:ground", List.of()));
    }

    @StarlarkMethod(name = "setting", doc = "Chosen setting.", parameters = {
        @Param(name = "key"), @Param(name = "default", defaultValue = "None", named = true)})
    public Object setting(String key, Object fallback) throws EvalException {
        return switch (building.settings().get(key)) {
            case ByteTag flag -> flag.getAsByte() != 0;
            case IntTag count -> StarlarkInt.of(count.getAsInt());
            case StringTag choice -> choice.getAsString();
            case null -> fallback;
            default -> ScriptValues.readPlain(NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, building.settings().get(key)),
                Mutability.IMMUTABLE);
        };
    }

    @StarlarkMethod(name = "find", doc = "Cells matching all filters.", parameters = {
        @Param(name = "block", defaultValue = "None", named = true, positional = false),
        @Param(name = "part", defaultValue = "None", named = true, positional = false),
        @Param(name = "label", defaultValue = "None", named = true, positional = false)})
    public StarlarkList<Tuple> find(Object block, Object part, Object label) throws EvalException {
        return tuples(select(block, part, label));
    }

    private List<BlockPos> select(Object block, Object part, Object label) throws EvalException {
        for (Object filter : List.of(block, part, label)) {
            if (filter != Starlark.NONE && !(filter instanceof String)) {
                throw Starlark.errorf("filters must be strings or None");
            }
        }
        Set<BlockPos> parts = marked("part:", part);
        Set<BlockPos> labels = marked("label:", label);
        return building.cells().stream().filter(cell -> {
            ScriptRuntime.checkTime();
            return (parts == null || parts.contains(cell)) && (labels == null || labels.contains(cell))
                && matches(cell, block);
        }).toList();
    }

    private Set<BlockPos> marked(String prefix, Object filter) {
        return filter == Starlark.NONE ? null
            : new HashSet<>(building.marks().cells().getOrDefault(prefix + filter, List.of()));
    }

    private boolean matches(BlockPos cell, Object filter) {
        if (filter == Starlark.NONE) {
            return true;
        }
        BlockState state = states.get(cell);
        String name = (String) filter;
        ResourceLocation id = ResourceLocation.tryParse(name.startsWith("#") ? name.substring(1) : name);
        return state != null && id != null && (name.startsWith("#")
            ? state.is(TagKey.create(Registries.BLOCK, id))
            : BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(id));
    }

    @StarlarkMethod(name = "box", doc = "Bounding box of marked cells.", parameters = {
        @Param(name = "part", defaultValue = "None", named = true, positional = false),
        @Param(name = "label", defaultValue = "None", named = true, positional = false)})
    public Object box(Object part, Object label) throws EvalException {
        var bounds = BoundingBox.encapsulatingPositions(select(Starlark.NONE, part, label));
        if (bounds.isEmpty()) {
            return Starlark.NONE;
        }
        var box = bounds.get();
        return Dict.immutableCopyOf(Map.of("min", tuple(new BlockPos(box.minX(), box.minY(), box.minZ())),
            "max", tuple(new BlockPos(box.maxX(), box.maxY(), box.maxZ()))));
    }

    @StarlarkMethod(name = "local", doc = "Transform local coordinates.", parameters = {
        @Param(name = "x"), @Param(name = "y"), @Param(name = "z")})
    public Tuple local(StarlarkInt x, StarlarkInt y, StarlarkInt z) throws EvalException {
        int a = x.toInt("x");
        int b = y.toInt("y");
        int c = z.toInt("z");
        BlockPos offset = switch (building.facing()) {
            case EAST -> new BlockPos(-c, b, a);
            case SOUTH -> new BlockPos(-a, b, -c);
            case WEST -> new BlockPos(c, b, -a);
            default -> new BlockPos(a, b, c);
        };
        return tuple(building.anchor().cell().offset(offset));
    }

    @StarlarkMethod(name = "block_path", doc = "State path of a cell.", parameters = {@Param(name = "cell")})
    public String blockPath(Tuple cell) throws EvalException {
        if (cell.size() != 3 || cell.stream().anyMatch(value -> !(value instanceof StarlarkInt))) {
            throw Starlark.errorf("expected a cell tuple");
        }
        return "blocks/" + StateRegistry.segment(realm()) + "/" + cell.get(0) + "," + cell.get(1) + "," + cell.get(2);
    }

    @StarlarkMethod(name = "delegation", doc = "Default registration for a cell.", parameters = {@Param(name = "cell")})
    public Object delegation(Tuple cell) throws EvalException {
        blockPath(cell);
        var pos = new BlockPos(((StarlarkInt) cell.get(0)).toInt("x"),
            ((StarlarkInt) cell.get(1)).toInt("y"), ((StarlarkInt) cell.get(2)).toInt("z"));
        String kind = delegations.get(pos);
        return kind == null ? Starlark.NONE : kind;
    }

    private static StarlarkList<Tuple> tuples(List<BlockPos> cells) {
        return StarlarkList.immutableCopyOf(cells.stream().map(BuildingView::tuple).toList());
    }

    private static Tuple tuple(BlockPos cell) {
        return Tuple.of(StarlarkInt.of(cell.getX()), StarlarkInt.of(cell.getY()), StarlarkInt.of(cell.getZ()));
    }
}
