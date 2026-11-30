import blockwright.minecraft.core.Args;
import blockwright.minecraft.core.Sync;
import dev.blockwright.api.Context;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.World;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;

public final class Task {
    public static Object run(Context ctx) throws Exception {
        return Sync.stamp(build(ctx));
    }

    private static Object build(Context ctx) {
        var args = Args.of(ctx);
        String name = args.string("name");
        var pattern = Pattern.inline(ResourceLocation.parse("folkways_vanilla:" + name), args.string("source"));
        var level = ctx.server().overworld();
        boolean uneven = name.equals("district_road") || name.equals("district_wall");
        for (int x = -20; x <= 20; x++) {
            for (int z = -20; z <= 20; z++) {
                int ground = uneven ? Math.floorDiv(x + 2, 5) : 0;
                for (int y = -9; y <= 15; y++) {
                    level.setBlock(new BlockPos(x, y, z),
                        (y < ground ? Blocks.STONE : y == ground ? Blocks.GRASS_BLOCK : Blocks.AIR)
                            .defaultBlockState(), 2);
                }
            }
        }
        // A gate is the crossing in a wall, so show the two adjacent wall segments too.
        if (name.equals("district_gate")) {
            for (int x = -12; x <= 12; x++) {
                if (Math.abs(x) <= 3) {
                    continue;
                }
                for (int z = -1; z <= 1; z++) {
                    for (int y = 1; y <= 4; y++) {
                        level.setBlock(new BlockPos(x, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
                    }
                }
            }
        }
        int halfWidth = uneven ? 12 : name.equals("district_gate") ? 3 : 5;
        int halfDepth = uneven || name.equals("district_gate") ? 1 : 5;
        var hint = new Hint.Zone(new BlockPos(-halfWidth, 1, -halfDepth),
            new BlockPos(halfWidth, 1, halfDepth));
        var drawn = pattern.drawOn(new Commission(hint, Chosen.defaults(pattern.knobs()), World.of(level),
            Direction.NORTH, 7L));
        if (!(drawn instanceof Drawn.Ready ready)) {
            return Map.of("ok", false, "refused", drawn.toString());
        }
        for (var cell : ready.draft().cells()) {
            level.setBlock(ready.corner().offset(cell.offset()), cell.state(), 2);
        }
        boolean supported = true;
        if (name.equals("district_wall")) {
            for (int x = -halfWidth; x <= halfWidth; x++) {
                int ground = Math.floorDiv(x + 2, 5);
                for (int z = -halfDepth; z <= halfDepth; z++) {
                    for (int y = ground + 1; y <= ground + 4; y++) {
                        supported &= level.getBlockState(new BlockPos(x, y, z)).is(Blocks.STONE_BRICKS);
                    }
                }
            }
        }
        return Map.of("ok", supported && !ready.draft().cells().isEmpty(), "cells", ready.draft().cells().size());
    }
}
