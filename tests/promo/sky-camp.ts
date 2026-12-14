import { readFileSync } from "node:fs";
import { defineTask, javaTask, type MinecraftServer } from "@izakyl/blockwright-minecraft";

// The promo profile does not load Camps. Draw the shipped bandit modules directly, with the
// same library as a generated encampment. Weather the masonry and tint the fabric on placement.
export async function stageCamp(server: MinecraftServer, x: number, y: number, z: number) {
  const directory = new URL("../../mods/camps/src/main/resources/data/folkways_camps/folkways/pattern/camp/", import.meta.url);
  const patterns = ["kit", "watchtower", "bandit_keep", "spawner_hut", "bandit_yard", "tent"];
  const sources = Object.fromEntries(patterns.map(name => [name, readFileSync(new URL(name + ".star", directory), "utf8")]));
  return server.run(CAMP, { x, y, z, ...sources });
}

const CAMP = defineTask<Record<string, string | number>, Record<string, unknown>>({
  name: "folkways.promo.sky-camp",
  side: "server",
  timeoutMs: 30_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.draft.Chosen",
      "io.github.izakyl.folkways.core.build.draft.Commission",
      "io.github.izakyl.folkways.core.build.draft.Drawn",
      "io.github.izakyl.folkways.core.build.draft.Hint",
      "io.github.izakyl.folkways.core.build.draft.Pattern",
      "io.github.izakyl.folkways.core.build.draft.World",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.entity.EntityType",
      "net.minecraft.world.level.block.Block",
      "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.level.block.entity.SpawnerBlockEntity",
      "net.minecraft.tags.BlockTags",
      "net.minecraft.world.level.block.Rotation",
      "net.minecraft.world.level.block.state.BlockState",
      "net.minecraft.world.level.block.state.properties.BlockStateProperties",
      "net.minecraft.world.level.levelgen.Heightmap",
      "java.util.Optional",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var center = new BlockPos((int) args.integer("x"), (int) args.integer("y"), (int) args.integer("z"));
var random = new java.util.Random(73);
class SetPiece {
    final Map<BlockPos, Integer> ground = new HashMap<>();

    void put(int x, int y, int z, Block block) {
        set(center.offset(x, y, z), block.defaultBlockState());
    }

    void set(BlockPos at, BlockState state) {
        level.setBlock(at, state, Block.UPDATE_CLIENTS);
    }

    // Sample bare terrain before adding the buildings. Leave the shore and the trees beyond the walls alone.
    int height(int x, int z) {
        var at = center.offset(x, 0, z);
        return ground.computeIfAbsent(at, key -> {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, key.getX(), key.getZ()) - 1;
            while (y > center.getY() - 12) {
                var pos = key.atY(y);
                var state = level.getBlockState(pos);
                if (state.isSolidRender(level, pos) && !state.is(BlockTags.LOGS)) break;
                y--;
            }
            return y - center.getY();
        });
    }

    void grade(int x, int z, int h, Block top) {
        var pos = center.offset(x, 0, z);
        int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) - center.getY();
        for (int y = Math.min(24, surface - 1); y > h; y--) put(x, y, z, Blocks.AIR);
        for (int y = height(x, z) + 1; y < h; y++) put(x, y, z, Blocks.DIRT);
        put(x, h, z, top);
        ground.put(pos, h);
    }

    void clearing() {
        // Sample the whole area up front so a roof or a flag can never be mistaken for terrain.
        for (int x = -21; x <= 21; x++) for (int z = -23; z <= 22; z++) height(x, z);
        for (int x = -21; x <= 21; x++) for (int z = -22; z <= 22; z++) {
            // A level strip under the arriving crew, then a worn, winding track down to the southern wood.
            double edge = Math.hypot(x * .93, z) + Math.sin(.65 * x + z * .22);
            boolean court = Math.abs(x) <= 8 && z >= -5 && z <= 4;
            double path = Math.abs(x - 2.6 * Math.sin(z * .31) - 1);
            boolean road = path < 1.3 + random.nextDouble() && z > -10;
            if (!court && edge > 15 && !road) continue;
            int h = height(x, z);
            boolean terrace = court || edge < 8.4 || (road && z < 10) || (z >= 5 && z < 8 && x > -6 && x < 3);
            if (terrace) h = 0;
            else if (edge < 12) h = Math.clamp(h, -1, 1);
            else if (h < -4) continue;
            boolean worn = edge < 11 && (Math.abs(z + 2 + Math.sin(x)) < 1 + random.nextDouble() * 2
                || random.nextInt(4) == 0);
            Block floor = Blocks.GRASS_BLOCK;
            if (road || worn) {
                floor = random.nextInt(3) == 0 ? Blocks.PACKED_MUD : Blocks.COARSE_DIRT;
                if (random.nextInt(7) == 0) floor = Blocks.GRAVEL;
            } else if (random.nextInt(7) == 0) floor = Blocks.PODZOL;
            grade(x, z, h, floor);
            if (!court && !road && random.nextInt(4) == 0) {
                put(x, h + 1, z, random.nextInt(3) == 0 ? Blocks.FERN : Blocks.SHORT_GRASS);
            }
        }
    }

    Block stone() {
        return switch (random.nextInt(6)) {
            case 0 -> Blocks.CRACKED_STONE_BRICKS;
            case 1 -> Blocks.MOSSY_STONE_BRICKS;
            case 2, 3 -> Blocks.MOSSY_COBBLESTONE;
            default -> Blocks.COBBLESTONE;
        };
    }

    void draw(String name, int x, int z, Rotation facing) {
        // Only the seven-by-seven footprint receives a level footing. Keep raised and sunken terraces.
        int h = Math.clamp(height(x, z), -3, 3);
        for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
            int surface = Math.clamp(height(x + i, z + j), h - 3, h);
            grade(x + i, z + j, surface, Blocks.GRASS_BLOCK);
        }
        var id = ResourceLocation.parse("folkways_camps:camp/" + name);
        var kit = ResourceLocation.parse("folkways_camps:camp/kit");
        var pattern = Pattern.parse(id, args.string(name),
            wanted -> wanted.equals(kit) ? Optional.of(args.string("kit")) : Optional.empty()).orElseThrow();
        var middle = center.offset(x, h, z);
        var corner = middle.offset(-3, 0, -3);
        var hint = new Hint.Zone(corner, corner.offset(6, 0, 6));
        var result = pattern.drawOn(new Commission(hint, Chosen.defaults(pattern.knobs()),
            World.of(level), Direction.NORTH, random.nextLong()));
        if (!(result instanceof Drawn.Ready ready) || !ready.missing().isEmpty()) {
            throw new IllegalStateException(name + " refused the camp site: " + result);
        }
        for (var cell : ready.draft().cells()) {
            var offset = ready.corner().offset(cell.offset()).subtract(middle);
            var at = middle.offset(offset.rotate(facing));
            var state = cell.state().rotate(facing);
            if (state.is(Blocks.COBBLESTONE)) state = stone().defaultBlockState();
            if (state.is(Blocks.OAK_PLANKS) && offset.getY() >= 7) {
                state = (offset.getY() == 7 ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS).defaultBlockState();
            }
            if (state.is(Blocks.BROWN_WOOL)) {
                int seam = Math.abs(offset.getZ());
                state = (seam == 2 ? Blocks.ORANGE_TERRACOTTA : seam == 3 ? Blocks.NETHER_WART_BLOCK
                    : Blocks.RED_TERRACOTTA).defaultBlockState();
            }
            set(at, state);
            if (level.getBlockEntity(at) instanceof SpawnerBlockEntity spawner) {
                spawner.setEntityId(EntityType.ZOMBIE, level.getRandom());
            }
        }
    }

    void tower(int x, int z, int length) {
        draw("watchtower", x, z, Rotation.NONE);
        int peak = height(x, z) + 10;
        for (int i = 1; i <= 5; i++) put(x, peak + i, z, Blocks.DARK_OAK_FENCE);
        // The two pennants trail in the same wind, with frayed tails.
        for (int d = 1; d <= length; d++) {
            int row = peak + 5 - (d > 3 ? 1 : 0);
            put(x - d, row, z, Blocks.RED_WOOL);
            if (d < length) put(x - d, row - 1, z, d == 2 ? Blocks.ORANGE_WOOL : Blocks.RED_WOOL);
            if (d <= 2) put(x - d, row - 2, z, Blocks.RED_NETHER_BRICKS);
        }
        for (int dx : new int[]{-2, 2}) {
            var at = center.offset(x + dx, peak - 4, z + 2);
            if (level.getBlockState(at.above(2)).isAir()) continue;
            put(x + dx, peak - 3, z + 2, Blocks.CHAIN);
            set(at, Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
        }
    }

    // Fit the broken palisade to each contour. Gaps have fallen stones, weathered posts and tufts of moss.
    void wall(int x, int z) {
        int h = height(x, z);
        if (h < -5) return;
        grade(x, z, h, Blocks.COARSE_DIRT);
        int crest = random.nextInt(6);
        if (crest == 0) {
            put(x, h + 1, z, Blocks.MOSSY_COBBLESTONE_SLAB);
            return;
        }
        put(x, h + 1, z, stone());
        if (crest == 1) {
            put(x, h + 2, z, Blocks.MOSS_CARPET);
            return;
        }
        put(x, h + 2, z, crest == 2 ? stone() : Blocks.SPRUCE_LOG);
        if (crest >= 4) put(x, h + 3, z, Blocks.SPRUCE_LOG);
        if (crest == 5) put(x, h + 4, z, Blocks.DARK_OAK_FENCE);
    }

    void overgrow(int x, int z) {
        var ivy = Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
        for (int i = -2; i <= 2; i++) for (int j = -1; j <= 1; j++) {
            int h = height(x + i, z + j) + 1;
            int rise = 3 - Math.abs(i) - Math.abs(j) - random.nextInt(2);
            for (int y = 0; y < rise; y++) {
                var at = center.offset(x + i, h + y, z + j);
                if (!level.getBlockState(at).canBeReplaced()) break;
                set(at, y == 0 && random.nextBoolean() ? stone().defaultBlockState() : ivy);
            }
        }
    }

    void supplies(int x, int z) {
        int h = height(x, z) + 1;
        put(x, h, z, Blocks.BARREL);
        put(x, h + 1, z, Blocks.LANTERN);
        put(x + 1, height(x + 1, z) + 1, z, Blocks.HAY_BLOCK);
        put(x, height(x, z + 1) + 1, z + 1, Blocks.MOSSY_COBBLESTONE_SLAB);
    }
}
var set = new SetPiece();
set.clearing();
set.tower(-10, -12, 5);
set.tower(13, -8, 4);
set.draw("bandit_keep", 1, -13, Rotation.CLOCKWISE_180);
set.draw("bandit_yard", -10, 10, Rotation.NONE);
set.draw("spawner_hut", -13, -2, Rotation.CLOCKWISE_90);
set.draw("tent", 14, 4, Rotation.COUNTERCLOCKWISE_90);
set.draw("tent", -4, -20, Rotation.CLOCKWISE_90);
for (int x = -12; x <= 13; x++) {
    if (x < -8 || x >= 1) set.wall(x, -18 + (x > 6 ? (x - 6) / 2 : 0));
    if (x < -4 || x > 5) set.wall(x, 16 - Math.abs(x) / 5);
}
for (int z = -12; z <= 12; z++) {
    if (z < -6 || z > 2) set.wall(-17 + Math.abs(z) / 5, z);
    if (z < 9) set.wall(19 - Math.abs(z) / 6, z);
}
// Remains of the stone entry, half swallowed by the forest. Leave the approach open to the camera.
for (int sign : new int[]{-1, 1}) {
    int x = 5 * sign;
    int z = sign == 1 ? 13 : 14;
    for (int i = 0; i < 5; i++) {
        int h = set.height(x + i * sign, z);
        for (int y = 1; y <= 4 - i; y++) set.put(x + i * sign, h + y, z, set.stone());
        set.put(x + i * sign, h + 5 - i, z, Blocks.MOSSY_COBBLESTONE_SLAB);
    }
}
for (int[] bush : new int[][]{{-7, 14}, {7, 14}, {-9, 8}, {12, 9}, {-8, -9}, {-5, -12}, {6, -11}, {11, -5},
        {-10, 3}, {16, 12}, {18, -3}, {-16, 5}, {4, -8}, {-7, 6}}) {
    set.overgrow(bush[0], bush[1]);
}
set.supplies(-6, -7);
set.supplies(7, -7);
set.supplies(-8, 5);
set.supplies(8, 5);
set.put(-9, set.height(-9, 1) + 1, 1, Blocks.CAMPFIRE);
set.put(10, set.height(10, -4) + 1, -4, Blocks.CAMPFIRE);
int guards = 0;
for (int[] point : new int[][]{{-5, -5}, {4, 4}, {-6, 2}, {6, -2}, {-2, 4}, {2, -5}}) {
    var guard = EntityType.VINDICATOR.create(level);
    guard.moveTo(center.getX() + point[0] + 0.5, center.getY() + 1,
        center.getZ() + point[1] + 0.5, random.nextInt(360), 0);
    guard.setPersistenceRequired();
    if (level.addFreshEntity(guard)) guards++;
}
return Sync.stamp(Map.of("guards", guards, "modules", 7));
`,
  }),
});
