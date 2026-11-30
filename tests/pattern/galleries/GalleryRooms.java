import blockwright.minecraft.core.Args;
import blockwright.minecraft.core.Sync;
import dev.blockwright.api.Context;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;

public final class Task {
    public static Object run(Context ctx) {
        var level = ctx.server().overworld();
        var reports = new ArrayList<Object>();
        // Use the feet returned by the drawing instead of assuming the ground or upper floor's world Y.
        for (Object rawHouse : Args.of(ctx).list("houses")) {
            var house = (Map<?, ?>) rawHouse;
            var feet = (List<?>) house.get("feet");
            var grades = new ArrayList<Integer>();
            var details = new ArrayList<String>();
            for (Object rawFoot : feet) {
                var foot = (List<?>) rawFoot;
                var at = new BlockPos(((Number) foot.get(0)).intValue(), ((Number) foot.get(1)).intValue(),
                    ((Number) foot.get(2)).intValue());
                var state = level.getBlockState(at);
                if (!state.is(Blocks.RED_BED) || state.getValue(BedBlock.PART) != BedPart.FOOT) {
                    throw new AssertionError("Missing bed foot at " + at);
                }
                var head = level.getBlockState(at.relative(state.getValue(BedBlock.FACING)));
                if (!head.is(Blocks.RED_BED) || head.getValue(BedBlock.PART) != BedPart.HEAD
                        || head.getValue(BedBlock.FACING) != state.getValue(BedBlock.FACING)) {
                    throw new AssertionError("Invalid bed head at " + at);
                }
                var rooms = new HousingRooms();
                rooms.request(level, at);
                for (int step = 0; step < 256 && rooms.get(level, at).grade() == HousingRooms.Grade.PENDING; step++) {
                    rooms.tick();
                }
                var room = rooms.get(level, at);
                grades.add(room.grade().tier);
                String detailsOfRoom = room.toString();
                if (!room.lit()) {
                    var dark = rooms.surveyed(level).stream().flatMap(cached -> cached.cells().stream())
                        .filter(cell -> level.getMaxLocalRawBrightness(cell) < 8
                            || level.getMaxLocalRawBrightness(cell.above()) < 8)
                        .sorted().limit(24).map(cell -> cell.toShortString() + " " + level.getBlockState(cell)
                            + " light=" + level.getMaxLocalRawBrightness(cell) + "/"
                            + level.getMaxLocalRawBrightness(cell.above())).toList();
                    detailsOfRoom += " dark=" + dark + " first=" + lightFailure(level, at);
                }
                details.add(detailsOfRoom);
            }
            reports.add(Map.of("beds", feet.size(), "grades", grades, "details", details));
        }
        return Sync.stamp(reports);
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
