import { defineTask, javaTask, type MinecraftServer } from "@izakyl/blockwright-minecraft";

// A camp from Hostile Camps, filed against the colony like any spawned one so it alerts, offers its loot and
// decays once cleared. The director picks a random spot on its spawn ring; reflection seats it where the
// cameras are, through the same placement the director uses.
export type Camp = { camp: string; core: number[]; stage: number; modules: string[]; chests: number[][];
  spawners: number[][]; status: string; blocks: number; gone?: boolean };

export function stageCamp(server: MinecraftServer, colony: string, x: number, z: number) {
  return server.run(CAMP, { colony, x, z, op: "spawn" });
}

/** One growth stage, its modules placed at once around the core; a seed makes where they land repeatable. */
export function growCamp(server: MinecraftServer, camp: string, seed?: number) {
  return server.run(CAMP, { camp, op: "grow", ...(seed !== undefined ? { seed } : {}) });
}

export function campStatus(server: MinecraftServer, camp: string) {
  return server.run(CAMP, { camp, op: "status" });
}

/** Guards standing their posts in the yard: vindicators and pillagers, held in place until alerted. */
export function postGuards(server: MinecraftServer, points: number[][]) {
  return server.run(GUARDS, { points });
}

export const CAMP = defineTask<Record<string, unknown>, Camp>({
  name: "folkways.promo.sky-camp", side: "server", timeoutMs: 30_000,
  source: javaTask({
    imports: [
      "net.minecraft.core.BlockPos",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.server.level.ServerLevel",
      "net.minecraft.util.RandomSource",
      "net.minecraft.world.level.block.Mirror",
      "net.minecraft.world.level.block.Rotation",
      "java.lang.reflect.Method",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var server = ctx.server();
var pkg = "io.github.izakyl.folkways.hostilecamps.";
var dataClass = Class.forName(pkg + "CampsData");
var data = method(dataClass, "of").invoke(null, server);
var camps = (Map<UUID, Object>) field(dataClass, "camps").get(data);
var directorClass = Class.forName(pkg + "CampDirector");
var director = method(directorClass, "of").invoke(null, server);
var defs = (Map<?, ?>) method(Class.forName(pkg + "CampDefinitions"), "all").invoke(null);
var campClass = Class.forName(pkg + "CampsData$Camp");
var random = RandomSource.create(73);
Object camp;
String op = args.string("op");
if (op.equals("spawn")) {
    var id = ResourceLocation.parse("folkways_hostile_camps:bandit_camp");
    var def = defs.get(id);
    var modules = (List<ResourceLocation>) method(def.getClass(), "draw").invoke(def, 0, random);
    var moduleClass = Class.forName(pkg + "CampModule");
    var module = method(moduleClass, "load", ServerLevel.class, ResourceLocation.class).invoke(null, level, modules.getFirst());
    var sites = Class.forName(pkg + "CampSites");
    var center = new BlockPos((int) args.integer("x"), 80, (int) args.integer("z"));
    var find = sites.getMethod("find", ServerLevel.class, BlockPos.class, moduleClass, Rotation.class, Mirror.class,
        int.class, RandomSource.class);
    var site = ((Optional<?>) find.invoke(null, level, center, module, Rotation.CLOCKWISE_90, Mirror.NONE, 6, random))
        .orElseThrow(() -> new IllegalStateException("No camp site near " + center));
    var origin = (BlockPos) site.getClass().getMethod("origin").invoke(site);
    var ctor = campClass.getDeclaredConstructors()[0];
    ctor.setAccessible(true);
    camp = ctor.newInstance(UUID.randomUUID(), id, UUID.fromString(args.string("colony")), level.dimension(), origin,
        level.getGameTime());
    method(directorClass, "place").invoke(director, level, camp, module, site, def);
    camps.put((UUID) field(campClass, "id").get(camp), camp);
    method(dataClass, "setDirty").invoke(data);
} else {
    camp = camps.get(UUID.fromString(args.string("camp")));
    if (camp == null) return Map.of("camp", args.string("camp"), "gone", true);
    if (op.equals("grow")) {
        // The director draws modules and their spots from the level's random.
        if (args.has("seed")) level.getRandom().setSeed((long) args.integer("seed"));
        if (!(boolean) method(directorClass, "grow").invoke(director, camp)) throw new IllegalStateException("Camp did not grow");
        var def = defs.get(field(campClass, "definition").get(camp));
        var pending = (List<?>) field(campClass, "pending").get(camp);
        var place = method(directorClass, "placePending");
        for (int tries = 0; !pending.isEmpty() && tries < 40; tries++) place.invoke(director, level, camp, def);
    }
}
var modules = new ArrayList<String>();
for (var module : (List<?>) field(campClass, "modules").get(camp)) modules.add(module.toString());
var core = (BlockPos) field(campClass, "core").get(camp);
var chests = new ArrayList<Object>();
for (var pos : (List<BlockPos>) field(campClass, "chests").get(camp)) chests.add(List.of(pos.getX(), pos.getY(), pos.getZ()));
var spawners = new ArrayList<Object>();
for (var pos : (List<BlockPos>) field(campClass, "spawners").get(camp)) spawners.add(List.of(pos.getX(), pos.getY(), pos.getZ()));
return Map.of("camp", field(campClass, "id").get(camp).toString(), "core", List.of(core.getX(), core.getY(), core.getZ()),
    "stage", field(campClass, "stage").get(camp), "status", field(campClass, "status").get(camp).toString(),
    "blocks", ((java.util.Collection<?>) field(campClass, "blocks").get(camp)).size(), "modules", modules, "chests", chests,
    "spawners", spawners);
`,
    members: `
static Method method(Class<?> type, String name, Class<?>... parameters) throws Exception {
    Method found = null;
    if (parameters.length > 0) found = type.getDeclaredMethod(name, parameters);
    else for (var at = type; at != null && found == null; at = at.getSuperclass()) {
        for (var candidate : at.getDeclaredMethods()) if (candidate.getName().equals(name)) found = candidate;
    }
    if (found == null) throw new NoSuchMethodException(type.getName() + "." + name);
    found.setAccessible(true);
    return found;
}

static java.lang.reflect.Field field(Class<?> type, String name) throws Exception {
    var found = type.getDeclaredField(name);
    found.setAccessible(true);
    return found;
}
`,
  }),
});

export const GUARDS = defineTask<{ points: number[][] }, number>({
  name: "folkways.promo.sky-guards", side: "server",
  source: javaTask({
    imports: ["net.minecraft.world.entity.EntityType", "net.minecraft.world.entity.MobSpawnType",
      "net.minecraft.world.level.levelgen.Heightmap", "net.minecraft.core.BlockPos"],
    body: `
var level = ctx.server().overworld();
int placed = 0;
for (var raw : Args.of(ctx).list("points")) {
    var point = (List<?>) raw;
    int x = ((Number) point.get(0)).intValue(), z = ((Number) point.get(1)).intValue();
    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    var type = placed % 3 == 1 ? EntityType.PILLAGER : EntityType.VINDICATOR;
    var guard = type.create(level);
    guard.moveTo(x + .5, y, z + .5, (placed * 97) % 360, 0);
    guard.setPersistenceRequired();
    guard.finalizeSpawn(level, level.getCurrentDifficultyAt(new BlockPos(x, y, z)), MobSpawnType.COMMAND, null);
    if (level.addFreshEntity(guard)) placed++;
}
return placed;
`,
  }),
});
