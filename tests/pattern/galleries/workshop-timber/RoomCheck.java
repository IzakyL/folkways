import blockwright.minecraft.core.Sync;
import dev.blockwright.api.Context;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

public final class Task {
    public static Object run(Context ctx) {
        var level = ctx.server().overworld();
        var anchor = BlockPos.betweenClosedStream(new BlockPos(-12, 1, -12), new BlockPos(12, 6, 12))
            .filter(pos -> level.getBlockState(pos).is(Blocks.CRAFTING_TABLE))
            .findFirst().orElseThrow().immutable();
        var rooms = new HousingRooms();
        rooms.request(level, anchor);
        for (int step = 0; step < 256 && rooms.get(level, anchor).grade() == HousingRooms.Grade.PENDING; step++) {
            rooms.tick();
        }
        var room = rooms.get(level, anchor);
        var dark = rooms.surveyed(level).stream().flatMap(cached -> cached.cells().stream())
            .filter(cell -> level.getMaxLocalRawBrightness(cell) < 8
                || level.getMaxLocalRawBrightness(cell.above()) < 8)
            .sorted().limit(32).map(cell -> cell.toShortString() + " " + level.getBlockState(cell)
                + " light=" + level.getMaxLocalRawBrightness(cell) + "/"
                + level.getMaxLocalRawBrightness(cell.above())).toList();
        return Sync.stamp(Map.of("dark", dark, "first", room.lit() ? "" : lightFailure(level, anchor), "lit", room.lit(), "entrance", room.entrance(), "beds", room.beds(),
            "problem", room.problem(), "area", room.area(), "room", room.toString(), "tier", room.grade().tier));
    }

    private static String lightFailure(net.minecraft.server.level.ServerLevel level, BlockPos anchor) {
        try {
            var survey = Class.forName(HousingRooms.class.getName() + "$Survey");
            var constructor = survey.getDeclaredConstructor(net.minecraft.server.level.ServerLevel.class, BlockPos.class);
            var step = survey.getDeclaredMethod("step", int.class);
            var open = survey.getDeclaredField("open");
            var lit = survey.getDeclaredField("lit");
            constructor.setAccessible(true);
            step.setAccessible(true);
            open.setAccessible(true);
            lit.setAccessible(true);
            var scan = constructor.newInstance(level, anchor);
            var queue = (java.util.ArrayDeque<BlockPos>) open.get(scan);
            while (!queue.isEmpty()) {
                BlockPos cell = queue.peekFirst();
                step.invoke(scan, 1);
                if (!lit.getBoolean(scan)) {
                    var details = new java.util.ArrayList<String>();
                    for (int y = 0; y <= 3; y++) {
                        BlockPos at = cell.above(y);
                        details.add(at.toShortString() + " " + level.getBlockState(at) + "="
                            + level.getMaxLocalRawBrightness(at));
                    }
                    return details.toString();
                }
            }
            return "light failure did not recur";
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }
}
