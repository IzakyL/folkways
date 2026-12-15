import blockwright.minecraft.core.Args;
import dev.blockwright.api.Context;
import io.github.izakyl.folkways.core.build.Building;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.ship.ShipAssemblies;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;

/**
 * An airship of every combat room, put together as the ship editor joins them and set down in the world at the
 * given corner: a cockpit, four corridors, the power room at the far end, and on the corridors' sides the lookout,
 * medbay, cargo hold, bomb bay, winch, drop pod bay and gun deck, with the magazine hung under the gun deck's hoist.
 * With a colony it is also the colony's finished building, so its labelled stations are facilities of Control.
 * With stamp 0 nothing is set down, for a look at the ground first. Answers each room's pattern, bounds and blocks, and where each station label stands.
 */
public final class Task {
    public static Object run(Context ctx) {
        var args = Args.of(ctx);
        var level = ctx.server().overworld();
        var logic = new ShipAssemblies();
        var cockpit = room("cockpit");
        var forward = corridor();
        var midship = corridor();
        var aft = corridor();
        var gunway = corridor();
        var gunDeck = room("gun_deck");
        var assembly = new ShipAssembly(List.of(cockpit), List.of());
        assembly = attach(logic, assembly, cockpit, "door", forward, "back");
        assembly = attach(logic, assembly, forward, "front", midship, "back");
        assembly = attach(logic, assembly, midship, "front", aft, "back");
        assembly = attach(logic, assembly, aft, "front", gunway, "back");
        assembly = attach(logic, assembly, gunway, "front", room("power"), "door");
        assembly = attach(logic, assembly, forward, "left", room("lookout"), "door");
        assembly = attach(logic, assembly, forward, "right", room("medbay"), "door");
        assembly = attach(logic, assembly, midship, "left", room("cargo_hold"), "door");
        assembly = attach(logic, assembly, midship, "right", room("bomb_bay"), "door");
        assembly = attach(logic, assembly, aft, "left", room("winch"), "door");
        assembly = attach(logic, assembly, aft, "right", room("droppod"), "door");
        assembly = attach(logic, assembly, gunway, "left", gunDeck, "door");
        assembly = attach(logic, assembly, gunDeck, "hoist", room("magazine"), "hoist");
        var compiled = logic.compile(assembly, "Combat airship", level.getGameTime());

        var base = new BlockPos((int) args.integer("x"), (int) args.integer("y"), (int) args.integer("z"));
        boolean stamp = args.integer("stamp") != 0;
        List<BlockPos> cells = new ArrayList<>();
        for (var block : compiled.blueprint().blocks()) {
            cells.add(base.offset(block.offset()));
        }
        // Every block first, quietly; then each tells its neighbours, so the gun's mount assembles on its redstone.
        if (stamp) {
            for (var block : compiled.blueprint().blocks()) {
                level.setBlock(base.offset(block.offset()), block.state(), 2 | 16);
            }
            for (var at : cells) {
                level.updateNeighborsAt(at, level.getBlockState(at).getBlock());
            }
            // A cannon's blocks join one another as each is placed beside the last, and the gun's mount assembles as
            // its redstone comes on with the cannon in place: the order a builder keeps and a stamp does not.
            var join = cannonJoin();
            for (var cell : compiled.marks().cells().getOrDefault("part:cannon", List.of())) {
                if (join != null) {
                    try {
                        join.invoke(null, level, base.offset(cell));
                    } catch (ReflectiveOperationException error) {
                        throw new IllegalStateException(error);
                    }
                }
            }
            for (var cell : compiled.marks().cells().getOrDefault("part:assembly", List.of())) {
                var at = base.offset(cell);
                var state = level.getBlockState(at);
                level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
                level.setBlockAndUpdate(at, state);
            }
        }
        String colony = args.string("colony");
        String building = "";
        if (stamp && !colony.isEmpty()) {
            var owner = Colonies.of(ctx.server(), UUID.fromString(colony)).orElseThrow();
            var id = UUID.randomUUID();
            // A building's marks stand in the world's cells, as a finished blueprint's do.
            Buildings.completed(owner, new Building(id, "blueprint:combat_airship", new CompoundTag(), "Combat airship",
                WorldPos.of(level, base), Direction.NORTH, cells, compiled.marks().moved(base), level.getGameTime()));
            building = id.toString();
        }

        Map<UUID, String> patterns = new LinkedHashMap<>();
        for (var placed : assembly.rooms()) {
            patterns.put(placed.id(), placed.pattern().getPath());
        }
        List<Object> rooms = new ArrayList<>();
        Map<String, Object> labels = new TreeMap<>();
        for (var mark : compiled.marks().cells().entrySet()) {
            String key = mark.getKey();
            if (key.startsWith("label:room:")) {
                var id = UUID.fromString(key.substring("label:room:".length()));
                int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
                int[] max = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
                Map<String, Integer> blocks = new TreeMap<>();
                for (var cell : mark.getValue()) {
                    var at = base.offset(cell);
                    min = new int[] {Math.min(min[0], at.getX()), Math.min(min[1], at.getY()), Math.min(min[2], at.getZ())};
                    max = new int[] {Math.max(max[0], at.getX()), Math.max(max[1], at.getY()), Math.max(max[2], at.getZ())};
                    var state = level.getBlockState(at);
                    if (!state.isAir()) {
                        blocks.merge(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), 1, Integer::sum);
                    }
                }
                rooms.add(Map.of("id", id.toString(), "pattern", patterns.getOrDefault(id, ""),
                    "min", vec(min), "max", vec(max), "blocks", blocks));
            } else if (key.startsWith("label:") && !key.startsWith("label:net:") && !mark.getValue().isEmpty()) {
                List<Object> at = new ArrayList<>();
                for (var cell : mark.getValue()) {
                    var pos = base.offset(cell);
                    at.add(vec(new int[] {pos.getX(), pos.getY(), pos.getZ()}));
                }
                labels.put(key.substring("label:".length()), at);
            }
        }
        return Map.of("rooms", rooms, "labels", labels, "blocks", cells.size(), "building", building);
    }

    // Create Big Cannons' own joining of a cannon block to its neighbours, when it is installed.
    private static java.lang.reflect.Method cannonJoin() {
        try {
            var type = Class.forName("rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock");
            for (var method : type.getMethods()) {
                if (method.getName().equals("onPlace") && java.lang.reflect.Modifier.isStatic(method.getModifiers())
                        && method.getParameterCount() == 2) {
                    return method;
                }
            }
        } catch (ClassNotFoundException missing) {
            return null;
        }
        return null;
    }

    private static Map<String, Integer> vec(int[] xyz) {
        return Map.of("x", xyz[0], "y", xyz[1], "z", xyz[2]);
    }

    private static ShipAssembly.Room room(String pattern) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "ship_" + pattern);
        var schema = Patterns.find(id).orElseThrow(() -> new IllegalStateException("no pattern " + id)).knobs();
        return new ShipAssembly.Room(UUID.randomUUID(), id, Chosen.defaults(schema).save(), BlockPos.ZERO, Rotation.NONE);
    }

    private static ShipAssembly.Room corridor() {
        var base = room("corridor");
        var knobs = base.knobs();
        knobs.putInt("length", 12);
        return new ShipAssembly.Room(base.id(), base.pattern(), knobs, base.origin(), base.rotation());
    }

    private static ShipAssembly attach(ShipAssemblies logic, ShipAssembly assembly, ShipAssembly.Room existing,
            String port, ShipAssembly.Room room, String newPort) {
        var snaps = logic.snap(assembly, new ShipAssembly.End(existing.id(), port), room, newPort);
        var snap = snaps.stream().filter(ShipAssemblies.Snap::fits).findFirst().orElseThrow(() ->
            new IllegalStateException(room.pattern() + " does not fit at " + port + ": "
                + snaps.stream().map(ShipAssemblies.Snap::problems).toList()));
        List<ShipAssembly.Room> rooms = new ArrayList<>(assembly.rooms());
        rooms.add(snap.room());
        List<ShipAssembly.Join> joins = new ArrayList<>(assembly.joins());
        joins.add(snap.join());
        return new ShipAssembly(rooms, joins);
    }
}
