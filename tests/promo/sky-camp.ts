import { readFileSync } from "node:fs";
import { defineTask, javaTask, type MinecraftServer } from "@izakyl/blockwright-minecraft";

// The promo profile does not load Camps. Draw the shipped bandit modules directly, with the
// same library and default materials as a generated encampment, around a clear landing court.
export async function stageCamp(server: MinecraftServer, x: number, y: number, z: number) {
  const directory = new URL("../../mods/camps/src/main/resources/data/folkways_camps/folkways/pattern/camp/", import.meta.url);
  const patterns = ["kit", "watchtower", "bandit_keep", "spawner_hut", "bandit_yard"];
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
      "java.util.Optional",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var center = new BlockPos((int) args.integer("x"), (int) args.integer("y"), (int) args.integer("z"));
class SetPiece {
    void put(int x, int y, int z, Block block) {
        level.setBlock(center.offset(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    void draw(String name, int x, int z) {
        var id = ResourceLocation.parse("folkways_camps:camp/" + name);
        var kit = ResourceLocation.parse("folkways_camps:camp/kit");
        var pattern = Pattern.parse(id, args.string(name),
            wanted -> wanted.equals(kit) ? Optional.of(args.string("kit")) : Optional.empty()).orElseThrow();
        var corner = center.offset(x - 3, 1, z - 3);
        var hint = new Hint.Zone(corner, corner.offset(6, 0, 6));
        var result = pattern.drawOn(new Commission(hint, Chosen.defaults(pattern.knobs()),
            World.of(level), Direction.NORTH, 7L));
        if (!(result instanceof Drawn.Ready ready) || !ready.missing().isEmpty()) {
            throw new IllegalStateException(name + " refused the camp site: " + result);
        }
        for (var cell : ready.draft().cells()) {
            var at = ready.corner().offset(cell.offset());
            level.setBlock(at, cell.state(), Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(at) instanceof SpawnerBlockEntity spawner) {
                spawner.setEntityId(EntityType.ZOMBIE, level.getRandom());
            }
        }
    }

    void tower(int x, int z) {
        draw("watchtower", x, z);
        for (int h = 12; h <= 16; h++) put(x, h, z, Blocks.DARK_OAK_FENCE);
        for (int d = 1; d <= 4; d++) {
            int dx = x - Integer.signum(x) * d;
            put(dx, 16, z, Blocks.RED_WOOL);
            put(dx, 15, z, d == 2 ? Blocks.YELLOW_WOOL : Blocks.RED_WOOL);
            if (d < 4) put(dx, 14, z, Blocks.RED_WOOL);
        }
        for (int dx : new int[]{-3, 3}) {
            for (int dz : new int[]{-3, 3}) put(x + dx, 9, z + dz, Blocks.LANTERN);
        }
    }
}
var set = new SetPiece();
var random = new java.util.Random(73);
for (int x = -16; x <= 16; x++) {
    for (int z = -16; z <= 16; z++) {
        int edge = Math.max(Math.abs(x), Math.abs(z));
        if (edge < 15 && random.nextInt(10) < 7) {
            set.put(x, 0, z, random.nextInt(4) == 0 ? Blocks.GRAVEL : Blocks.COARSE_DIRT);
        }
        int along = Math.min(Math.abs(x), Math.abs(z));
        if (edge != 16 || along == 5 || along == 6 || along == 7) continue;
        int height = along % 4 == 0 ? 4 : 2 + random.nextInt(2);
        set.put(x, 1, z, Blocks.COBBLESTONE);
        for (int h = 2; h <= height; h++) set.put(x, h, z, Blocks.SPRUCE_LOG);
        if (height == 4) set.put(x, 5, z, Blocks.LANTERN);
    }
}
set.draw("bandit_keep", 0, 11);
set.draw("bandit_yard", 0, -11);
for (int sign : new int[]{-1, 1}) {
    set.tower(11 * sign, -11);
    set.tower(11 * sign, 11);
    set.draw("spawner_hut", 11 * sign, 0);
    set.put(7 * sign, 1, 4 * sign, Blocks.CAMPFIRE);
    set.put(7 * sign, 1, -4 * sign, Blocks.HAY_BLOCK);
    set.put(7 * sign, 2, -4 * sign, Blocks.HAY_BLOCK);
    set.put(6 * sign, 1, -4 * sign, Blocks.BARREL);
}
int guards = 0;
for (int[] point : new int[][]{{-5, -6}, {4, 6}, {-6, 2}, {6, -2}, {-2, 5}, {2, -5}}) {
    var guard = EntityType.VINDICATOR.create(level);
    guard.moveTo(center.getX() + point[0] + 0.5, center.getY() + 1,
        center.getZ() + point[1] + 0.5, random.nextInt(360), 0);
    guard.setPersistenceRequired();
    if (level.addFreshEntity(guard)) guards++;
}
return Sync.stamp(Map.of("guards", guards, "modules", 8));
`,
  }),
});
