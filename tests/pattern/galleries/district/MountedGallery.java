import blockwright.minecraft.core.Args;
import blockwright.minecraft.core.Sync;
import dev.blockwright.api.Context;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

public final class Task {
    private final ServerLevel level;
    private final Pattern pattern;
    private int cells;

    private Task(Context ctx) {
        var args = Args.of(ctx);
        level = ctx.server().overworld();
        pattern = Pattern.inline(ResourceLocation.parse("folkways_vanilla:" + args.string("name")),
            args.string("source"));
    }

    public static Object run(Context ctx) throws Exception {
        return Sync.stamp(new Task(ctx).build(Args.of(ctx).string("name")));
    }

    private Object build(String name) {
        for (int x = -18; x <= 18; x++) {
            for (int z = -16; z <= 16; z++) {
                int ground = switch (name) {
                    case "district_terrace" -> Math.max(0, Math.min(7, Math.floorDiv(x + 10, 3)));
                    case "district_suspension_bridge" -> Math.abs(x) > 8 ? 4 : -5;
                    case "district_ceiling_transition", "district_cliff_transition" -> x < -8 ? 5 : 0;
                    case "district_switchback_stair" -> x < -9 ? 2 : 0;
                    default -> 0;
                };
                for (int y = -10; y <= 16; y++) {
                    level.setBlock(new BlockPos(x, y, z),
                        (y < ground ? Blocks.STONE : y == ground ? Blocks.GRASS_BLOCK : Blocks.AIR)
                            .defaultBlockState(), 2);
                }
            }
        }

        String refusal = switch (name) {
            case "district_terrace" -> draw(zone(-9, 1, -5, 9, 7, 5), Direction.NORTH, Direction.UP, Set.of());
            case "district_cliff_ladder" -> ladder();
            case "district_cliff_transition", "district_wall_walkway" -> walkway(name);
            case "district_ceiling_transition", "district_suspension_bridge" -> ceiling(name);
            case "district_switchback_stair" -> switchback();
            case "mounted_cottage" -> cottage();
            default -> throw new IllegalArgumentException(name);
        };
        return Map.of("ok", refusal == null && cells > 0, "cells", cells,
            "refused", refusal == null ? "" : refusal);
    }

    private void rock(int x1, int y1, int z1, int x2, int y2, int z2) {
        for (var at : BlockPos.betweenClosed(x1, y1, z1, x2, y2, z2)) {
            level.setBlock(at, Blocks.STONE.defaultBlockState(), 2);
        }
    }

    private static Hint.Zone zone(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new Hint.Zone(new BlockPos(x1, y1, z1), new BlockPos(x2, y2, z2));
    }

    private String draw(Hint.Zone hint, Direction facing, Direction normal, Set<SurfaceCell> anchors) {
        var drawn = pattern.drawOn(new Commission(hint, Chosen.defaults(pattern.knobs()), pattern.capture(level, hint),
            facing, 7L, normal, anchors));
        if (!(drawn instanceof Drawn.Ready ready) || ready.draft().cells().isEmpty()) {
            return hint + ": " + drawn;
        }
        for (var cell : ready.draft().cells()) {
            level.setBlock(ready.corner().offset(cell.offset()), cell.state(), 2);
        }
        cells += ready.draft().cells().size();
        return null;
    }

    // District streets commission one standing cell at a time, with the actual rock anchors.
    private String street(BlockPos feet, Direction normal, Set<SurfaceCell> anchors) {
        return draw(new Hint.Zone(feet, feet), Direction.SOUTH, normal, anchors);
    }

    private String wallStep(int x, int y, int z, int wallZ) {
        var upper = new SurfaceCell(new BlockPos(x, y - 1, wallZ), Direction.SOUTH);
        var lower = new SurfaceCell(upper.block().below(2), Direction.SOUTH);
        return street(new BlockPos(x, y, z), Direction.SOUTH, Set.of(upper, lower));
    }

    private String ladder() {
        rock(-8, 1, -10, 8, 10, -1);
        for (int y = 1; y <= 10; y++) {
            var feet = new BlockPos(0, y, 0);
            String refusal = street(feet, Direction.SOUTH, Set.of(new SurfaceCell(feet.north(), Direction.SOUTH)));
            if (refusal != null) {
                return refusal;
            }
        }
        return null;
    }

    private String walkway(String name) {
        rock(-10, 1, -12, 10, 12, -3);
        int y = name.equals("district_cliff_transition") ? 6 : 7;
        for (int x = -8; x <= 9; x++) {
            String refusal = wallStep(x, y, 0, -3);
            if (refusal != null) {
                return refusal;
            }
        }
        return null;
    }

    private String ceiling(String name) {
        boolean bridge = name.equals("district_suspension_bridge");
        // A rock lintel over the rear edge supplies ceiling anchors without hiding the deck.
        rock(-12, 10, -6, 12, 13, -2);
        if (!bridge) {
            rock(-12, 1, -10, -9, 13, -2);
        } else {
            rock(-13, 5, -6, -11, 13, -2);
            rock(11, 5, -6, 13, 13, -2);
        }
        for (int x = -8; x <= 8; x++) {
            var anchor = new SurfaceCell(new BlockPos(x, 10, -2), Direction.DOWN);
            String refusal = street(new BlockPos(x, 5 + (bridge ? 0 : 1), 0), Direction.DOWN, Set.of(anchor));
            if (refusal != null) {
                return refusal;
            }
        }
        return null;
    }

    private String switchback() {
        rock(-10, 1, -12, 10, 13, -3);
        // Two rising traverses on the same cliff, connected by a landing at the turn.
        for (int x = -9; x <= 8; x++) {
            String refusal = wallStep(x, 3 + (x + 9) / 5, 3, -3);
            if (refusal != null) {
                return refusal;
            }
        }
        for (int z = 2; z >= 0; z--) {
            String refusal = wallStep(8, 7, z, -3);
            if (refusal != null) {
                return refusal;
            }
        }
        for (int x = 7; x >= -9; x--) {
            String refusal = wallStep(x, 8 + (7 - x) / 5, 0, -3);
            if (refusal != null) {
                return refusal;
            }
        }
        return null;
    }

    private String cottage() {
        rock(-10, 1, -12, 10, 12, -3);
        var anchors = new HashSet<SurfaceCell>();
        for (int x : new int[] {-3, 3}) {
            for (int y : new int[] {4, 7}) {
                anchors.add(new SurfaceCell(new BlockPos(x, y, -3), Direction.SOUTH));
            }
        }
        return draw(zone(-3, 7, -1, 3, 7, 4), Direction.NORTH, Direction.SOUTH, anchors);
    }
}
