import blockwright.minecraft.core.Args;
import blockwright.minecraft.core.Sync;
import dev.blockwright.api.Context;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.FieldFence;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** Creative fields painted over rolling ground beside a printed road: a farm, a forestry and a farm off the road. */
public final class Task {
    public static Object run(Context ctx) throws Exception {
        return Sync.stamp(build(ctx));
    }

    static int ground(int x, int z) {
        return (int) Math.round(3 * Math.sin(x / 9.0) + 2.5 * Math.cos(z / 8.0) + (x > 20 ? (x - 20) / 3.0 : 0));
    }

    private static Object build(Context ctx) {
        Args.of(ctx);
        ServerLevel level = ctx.server().overworld();
        for (int x = -48; x <= 48; x++) {
            for (int z = -40; z <= 40; z++) {
                int top = ground(x, z);
                for (int y = -9; y <= 24; y++) {
                    var state = y < top - 2 ? Blocks.STONE : y < top ? Blocks.DIRT : y == top ? Blocks.GRASS_BLOCK
                        : Blocks.AIR;
                    level.setBlock(new BlockPos(x, y, z), state.defaultBlockState(), 2);
                }
            }
        }
        Colony colony = Colonies.mint(ctx.server());
        Map<String, Object> report = new LinkedHashMap<>();
        // The road runs east-west along z = 0, three cells wide.
        Set<Cell> road = Districts.polyline(List.of(new Cell(-44, 0), new Cell(44, 0)), 3);
        report.put("road", paint(level, colony, "road", new CompoundTag(), road));
        // A farm north of the road, a lopsided blob with a notch bitten from its far side.
        report.put("farm", paint(level, colony, "farm", crop("minecraft:wheat"), cells((x, z) ->
            z <= -2 && z >= -26 && x >= -40 && x <= -6
                && Math.pow((x + 23) / 18.0, 2) + Math.pow((z + 12) / 13.0, 2) <= 1.15
                && !(x > -20 && x < -12 && z < -18))));
        // A spruce forestry south of the road, with a stepped western edge.
        report.put("forestry", paint(level, colony, "forestry", crop("minecraft:spruce_sapling"), cells((x, z) ->
            z >= 2 && z <= 24 && x >= -30 + Math.max(0, (z - 2) / 4) * 3 && x <= 6
                && !(x > -4 && z > 16))));
        // Potatoes on the eastern rise, away from any road: one gate, toward the road.
        report.put("potatoes", paint(level, colony, "farm", crop("minecraft:potatoes"), cells((x, z) ->
            x >= 18 && x <= 36 && z <= -8 && z >= -24 && !(x >= 30 && z >= -13))));
        report.put("ok", true);
        return report;
    }

    static Set<Cell> cells(BiPredicate<Integer, Integer> inside) {
        Set<Cell> result = new HashSet<>();
        for (int x = -48; x <= 48; x++) {
            for (int z = -40; z <= 40; z++) {
                if (inside.test(x, z)) {
                    result.add(new Cell(x, z));
                }
            }
        }
        return result;
    }

    static CompoundTag crop(String id) {
        CompoundTag knobs = new CompoundTag();
        knobs.putString("crop", id);
        return knobs;
    }

    static Object paint(ServerLevel level, Colony colony, String kind, CompoundTag knobs, Set<Cell> cells) {
        Set<SurfaceCell> surfaces = new HashSet<>();
        for (Cell cell : cells) {
            surfaces.add(new SurfaceCell(new BlockPos(cell.x(), ground(cell.x(), cell.z()), cell.z()), Direction.UP));
        }
        UUID id = UUID.randomUUID();
        var result = Districts.paintSurfaces(level, colony, id,
            DistrictKinds.find(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", kind)).orElseThrow(),
            knobs, 7L, surfaces, false, true, false, "print");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("applied", result.applied());
        out.put("reason", result.reason());
        out.put("cells", cells.size());
        Districts.all(colony).stream().filter(district -> district.id().equals(id)).findFirst().ifPresent(district -> {
            out.put("ring", FieldFence.ring(district).size());
            List<String> gates = new ArrayList<>();
            FieldFence.gates(level, colony, district).forEach(gate -> gates.add(gate.at() + " " + gate.outward()));
            out.put("gates", gates);
        });
        return out;
    }
}
