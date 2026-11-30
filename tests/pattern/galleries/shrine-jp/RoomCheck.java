import blockwright.minecraft.core.Sync;
import dev.blockwright.api.Context;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public final class Task {
    public static Object run(Context ctx) throws Exception {
        return Sync.stamp(inspect(ctx));
    }

    private static Object inspect(Context ctx) {
        ServerLevel level = ctx.server().overworld();
        int minimumLight = 15;
        int roofed = 0;
        int doors = 0;
        for (int x = -5; x <= 5; x++) {
            for (int z = -9; z <= 1; z++) {
                BlockPos at = new BlockPos(x, 3, z);
                // Measure the walkable space, not the opaque interiors of workstations.
                if (level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
                    minimumLight = Math.min(minimumLight, level.getMaxLocalRawBrightness(at));
                }
                BlockPos roof = at.above(5);
                if (!level.getBlockState(roof).getCollisionShape(level, roof).isEmpty()) {
                    roofed++;
                }
            }
            var state = level.getBlockState(new BlockPos(x, 3, 2));
            if (state.is(Blocks.DARK_OAK_DOOR) && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
                doors++;
            }
        }
        return Map.of("light", minimumLight, "roofed", roofed, "doors", doors);
    }
}
