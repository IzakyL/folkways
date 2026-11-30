import blockwright.minecraft.core.Sync;
import dev.blockwright.api.Context;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.vanilla.person.living.DiningTables;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public final class Task {
    public static Object run(Context ctx) throws Exception {
        return Sync.stamp(inspect(ctx));
    }

    private static Object inspect(Context ctx) {
        ServerLevel level = ctx.server().overworld();
        int light = 15;
        int roofed = 0;
        int doors = 0;
        int tables = 0;
        int seats = 0;
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                BlockPos at = new BlockPos(x, 3, z);
                if (level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
                    light = Math.min(light, level.getMaxLocalRawBrightness(at));
                }
                for (int y = 4; y <= 12; y++) {
                    BlockPos roof = at.above(y);
                    if (!level.getBlockState(roof).getCollisionShape(level, roof).isEmpty()) {
                        roofed++;
                        break;
                    }
                }
                if (DiningTables.table(level, at)) {
                    tables++;
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        BlockPos chair = at.relative(side);
                        if (DiningTables.chair(level, chair)) {
                            for (Direction aisle : Direction.Plane.HORIZONTAL) {
                                BlockPos approach = chair.relative(aisle);
                                if (!DiningTables.table(level, approach) && Footing.withFeetAt(level, approach)
                                        && level.getFluidState(approach).isEmpty()) {
                                    seats++;
                                    break;
                                }
                            }
                        }
                    }
                }
            }
            var state = level.getBlockState(new BlockPos(x, 3, 6));
            if (state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
                doors++;
            }
        }
        return Map.of("light", light, "roofed", roofed, "doors", doors, "tables", tables, "seats", seats);
    }
}
