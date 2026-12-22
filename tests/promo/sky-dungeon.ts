import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

// The sortie's target: a When Dungeons Arise structure set down by the take where it wants it, and the tasks that
// count what it holds before and after the raid.

/**
 * A data pack that turns When Dungeons Arise's own world generation off, so the world round the zeppelin is
 * promo-sortie's and the only dungeon in it is the one the take places. Copy it into the server's world before
 * launch.
 */
export const DUNGEON_PACK = { "world/datapacks/folkways-sortie-dungeon": "tests/promo/sortie-dungeon-pack" };

export type Box = { min: number[]; max: number[] };

/**
 * Places a structure as `/place structure` does, its start in the chunk holding x, z, and answers its bounds and
 * pieces. The layout follows from the world seed and the chunk, so every take gets the same dungeon.
 */
export const PLACE = defineTask<{ id: string; x: number; z: number }, Box & { pieces: string[] }>({
  name: "folkways.promo.sortie-dungeon-place", side: "server", timeoutMs: 120_000,
  source: javaTask({
    imports: ["net.minecraft.core.BlockPos", "net.minecraft.core.SectionPos", "net.minecraft.core.registries.Registries",
      "net.minecraft.resources.ResourceLocation", "net.minecraft.world.level.ChunkPos",
      "net.minecraft.world.level.levelgen.structure.BoundingBox"],
    body: `
var a = Args.of(ctx);
var level = ctx.server().overworld();
var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ResourceLocation.parse(a.string("id")));
var gen = level.getChunkSource().getGenerator();
var start = structure.generate(level.registryAccess(), gen, gen.getBiomeSource(), level.getChunkSource().randomState(),
    level.getStructureManager(), level.getSeed(), new ChunkPos(new BlockPos((int) a.integer("x"), 0, (int) a.integer("z"))),
    0, level, biome -> true);
if (!start.isValid()) throw new IllegalStateException("The structure found no place to start");
var box = start.getBoundingBox();
ChunkPos.rangeClosed(new ChunkPos(SectionPos.blockToSectionCoord(box.minX()), SectionPos.blockToSectionCoord(box.minZ())),
    new ChunkPos(SectionPos.blockToSectionCoord(box.maxX()), SectionPos.blockToSectionCoord(box.maxZ()))).forEach(chunk -> {
  level.getChunk(chunk.x, chunk.z);
  start.placeInChunk(level, level.structureManager(), gen, level.getRandom(), new BoundingBox(chunk.getMinBlockX(),
      level.getMinBuildHeight(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxBuildHeight(), chunk.getMaxBlockZ()), chunk);
});
var pieces = new ArrayList<String>();
for (var piece : start.getPieces()) {
  var b = piece.getBoundingBox();
  var name = piece.toString();
  int at = name.lastIndexOf('/');
  pieces.add((at < 0 ? name : name.substring(at + 1).replace("]]>", "")) + " " + b.minX() + "," + b.minY() + "," + b.minZ()
      + ".." + b.maxX() + "," + b.maxY() + "," + b.maxZ());
}
return Map.of("min", List.of(box.minX(), box.minY(), box.minZ()), "max", List.of(box.maxX(), box.maxY(), box.maxZ()),
    "pieces", pieces);`,
  }),
});

export type Census = {
  /** Every container in the box: where, its block, the items it holds (a Lootr one: the player's share). */
  containers: { at: number[]; block: string; lootr: boolean; items: number }[];
  spawners: number[][];
  /** Items in the box's containers, Lootr ones counted by the player's share. */
  items: number;
  lootr: number;
  /** Hostile mobs alive in the box, by type. */
  hostiles: Record<string, number>;
  hostileAt: number[][];
};

/**
 * What the box holds: its containers and their items, its monster spawners and its hostile mobs. A container's loot
 * table is rolled first, as opening it would; a Lootr container is counted by the given player's own share, which
 * Lootr rolls for that player as the squad's opening would. A spawner is any block entity holding one, as the loot
 * order mines them.
 */
export const CENSUS = defineTask<Box & { player: string }, Census>({
  name: "folkways.promo.sortie-dungeon-census", side: "server",
  source: javaTask({
    imports: ["net.minecraft.core.BlockPos", "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.world.Container", "net.minecraft.world.RandomizableContainer",
      "net.minecraft.world.entity.monster.Enemy", "net.minecraft.world.entity.LivingEntity",
      "net.minecraft.world.level.BaseSpawner", "net.minecraft.world.level.block.entity.SpawnerBlockEntity",
      "net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity", "net.minecraft.world.phys.AABB",
      "net.minecraft.world.level.levelgen.structure.BoundingBox",
      "noobanidus.mods.lootr.common.api.LootrAPI",
      "noobanidus.mods.lootr.common.api.data.blockentity.ILootrBlockEntity"],
    body: `
var a = Args.of(ctx);
var level = ctx.server().overworld();
var player = ctx.server().getPlayerList().getPlayerByName(a.string("player"));
var lo = a.list("min"); var hi = a.list("max");
var box = BoundingBox.fromCorners(
    new BlockPos(((Number) lo.get(0)).intValue(), ((Number) lo.get(1)).intValue(), ((Number) lo.get(2)).intValue()),
    new BlockPos(((Number) hi.get(0)).intValue(), ((Number) hi.get(1)).intValue(), ((Number) hi.get(2)).intValue()));
var containers = new ArrayList<Object>();
var spawners = new ArrayList<Object>();
int items = 0, lootr = 0;
for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
  for (var entry : new ArrayList<>(level.getChunk(cx, cz).getBlockEntities().entrySet())) {
    var pos = entry.getKey(); var entity = entry.getValue();
    if (!box.isInside(pos)) continue;
    var at = List.of(pos.getX(), pos.getY(), pos.getZ());
    boolean holds = entity instanceof SpawnerBlockEntity;
    if (!holds && !(entity instanceof TrialSpawnerBlockEntity)) {
      for (Class<?> c = entity.getClass(); c != null && !holds; c = c.getSuperclass()) {
        for (var field : c.getDeclaredFields()) {
          if (!java.lang.reflect.Modifier.isStatic(field.getModifiers()) && BaseSpawner.class.isAssignableFrom(field.getType())) holds = true;
        }
      }
    }
    if (holds) { spawners.add(at); continue; }
    if (!(entity instanceof Container container)) continue;
    String block = BuiltInRegistries.BLOCK.getKey(entity.getBlockState().getBlock()).toString();
    boolean personal = entity instanceof ILootrBlockEntity;
    Container stock = container;
    if (personal) {
      lootr++;
      stock = LootrAPI.getInventory((ILootrBlockEntity) entity, player);
    } else if (entity instanceof RandomizableContainer table) {
      table.unpackLootTable(null);
    }
    int count = 0;
    if (stock != null) for (int i = 0; i < stock.getContainerSize(); i++) count += stock.getItem(i).getCount();
    items += count;
    containers.add(Map.of("at", at, "block", block, "lootr", personal, "items", count));
  }
}
var hostiles = new TreeMap<String, Integer>();
var hostileAt = new ArrayList<Object>();
for (var mob : level.getEntitiesOfClass(LivingEntity.class, AABB.of(box), e -> e instanceof Enemy && e.isAlive())) {
  hostiles.merge(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString(), 1, Integer::sum);
  hostileAt.add(List.of(mob.getBlockX(), mob.getBlockY(), mob.getBlockZ()));
}
var out = new LinkedHashMap<String, Object>();
out.put("containers", containers); out.put("spawners", spawners); out.put("items", items); out.put("lootr", lootr);
out.put("hostiles", hostiles); out.put("hostileAt", hostileAt);
return out;`,
  }),
});

/** Items in the given residents' own pack cells, and how many of those cells are still empty. */
export const PACKS = defineTask<{ ids: string[] }, { items: number; free: number; alive: number }>({
  name: "folkways.promo.sortie-dungeon-packs", side: "server",
  source: javaTask({ imports: ["io.github.izakyl.folkways.core.resident.api.Bodies"], body: `
var level = ctx.server().overworld();
int items = 0, free = 0, alive = 0;
for (var raw : Args.of(ctx).list("ids")) {
  var entity = level.getEntity(UUID.fromString((String) raw));
  if (entity == null || !entity.isAlive()) continue;
  alive++;
  var pack = Bodies.of(entity).orElseThrow().pack();
  for (int i = 0; i < pack.ownCells(); i++) {
    var stack = pack.getItem(i);
    items += stack.getCount();
    if (stack.isEmpty()) free++;
  }
}
return Map.of("items", items, "free", free, "alive", alive);` }),
});

/** For each block, the footings a loot stop could use next to it: all of them, then those in sight of it. */
export const FOOTINGS = defineTask<{ at: number[][] }, string[]>({
  name: "folkways.promo.sortie-dungeon-footings", side: "server",
  source: javaTask({ imports: ["io.github.izakyl.folkways.core.world.api.Reach", "net.minecraft.core.BlockPos"], body: `
var level = ctx.server().overworld();
var out = new ArrayList<String>();
for (var raw : Args.of(ctx).list("at")) {
  var p = (List<?>) raw;
  var at = new BlockPos(((Number) p.get(0)).intValue(), ((Number) p.get(1)).intValue(), ((Number) p.get(2)).intValue());
  var feet = Reach.footingsAround(level, at, 2, 2);
  var seen = feet.stream().filter(cell -> !cell.equals(at.above())).filter(cell -> Reach.inSight(level, cell, at)).toList();
  out.add(at.toShortString() + " feet=" + feet.size() + " seen=" + seen);
}
return out;` }),
});

const HUSKS = `
var foes = new ArrayList<Mob>();
for (var id : (List<?>) ctx.arg("foes")) {
  if (ctx.server().overworld().getEntity(UUID.fromString((String) id)) instanceof Mob mob && mob.isAlive()) foes.add(mob);
}
`;

/** Keeps the husks stood by sortie-landing's FOES whole through the barrage. */
export const SHELTER = defineTask<{ foes: string[] }, number>({
  name: "folkways.promo.sortie-dungeon-shelter", side: "server",
  source: javaTask({ imports: ["net.minecraft.world.entity.Mob"], body: `${HUSKS}
foes.forEach(mob -> mob.setInvulnerable(true));
return foes.size();` }),
});

/** Lets those husks move, each at the nearest of the residents. */
export const WAKE = defineTask<{ at: string[]; foes: string[] }, number>({
  name: "folkways.promo.sortie-dungeon-wake", side: "server",
  source: javaTask({ imports: ["net.minecraft.world.entity.LivingEntity", "net.minecraft.world.entity.Mob",
    "net.minecraft.world.entity.ai.attributes.Attributes"], body: `${HUSKS}
var prey = new ArrayList<LivingEntity>();
for (var id : (List<?>) ctx.arg("at")) {
  if (ctx.server().overworld().getEntity(UUID.fromString((String) id)) instanceof LivingEntity one) prey.add(one);
}
for (var mob : foes) {
  mob.setInvulnerable(false);
  mob.setNoAi(false);
  // Slow, so they are met where they stand: a squad on the attack fights only near where it is sent.
  mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.1);
  prey.stream().min(Comparator.comparingDouble(mob::distanceToSqr)).ifPresent(mob::setTarget);
}
return foes.size();` }),
});

/** How many of those husks still stand. */
export const FOES_LEFT = defineTask<{ foes: string[] }, number>({
  name: "folkways.promo.sortie-dungeon-foes-left", side: "server",
  source: javaTask({ imports: ["net.minecraft.world.entity.Mob"], body: `${HUSKS}
return foes.size();` }),
});

/** Takes away those that strayed out of the squad's reach. */
export const DISMISS = defineTask<{ foes: string[] }, number>({
  name: "folkways.promo.sortie-dungeon-dismiss", side: "server",
  source: javaTask({ imports: ["net.minecraft.world.entity.Mob"], body: `${HUSKS}
foes.forEach(Mob::kill);
return foes.size();` }),
});

/** Every facility of the colony as its card tells it, and the beef its cooks have in store. */
export const FACILITIES = defineTask<{ colony: string }, Record<string, unknown>>({
  name: "folkways.promo.sortie-facilities", side: "server",
  source: javaTask({ imports: ["io.github.izakyl.folkways.core.colony.api.Colonies",
    "io.github.izakyl.folkways.core.world.api.BlockLinks",
    "io.github.izakyl.folkways.core.facility.api.Operations"], body: `
var colony = Colonies.of(ctx.server(), UUID.fromString(Args.of(ctx).string("colony"))).orElseThrow();
var list = new ArrayList<String>();
for (var one : Operations.all(colony)) {
  var level = one.loaded(ctx.server()).orElse(null);
  var readings = new TreeMap<String, String>();
  if (level != null) one.readings(level).forEach((name, reading) ->
    readings.put(name, reading.read(level).map(Object::toString).orElse("-")));
  list.add(one.title().getString() + " | " + one.kind() + " | loaded=" + (level != null) + " | "
    + (level == null ? "" : one.facility().invalidReason(level).map(why -> "invalid: " + why.getString()).orElse("valid"))
    + " | operators=" + one.operators(colony).size() + " | running=" + one.running() + " recent=" + one.recent() + " | " + readings);
}
var goods = new TreeMap<String, Integer>();
colony.inventory().snapshot().stores().values().forEach(store -> store.entries().forEach(held ->
  goods.merge(held.prototype().getItem().toString(), 1, Integer::sum)));
var links = new LinkedHashMap<String, Object>();
var level = ctx.server().overworld();
BlockLinks.linker().ifPresent(linker -> linker.hubs(level).forEach((hub, to) ->
  links.put(hub.toShortString(), to.stream().map(at -> level.getBlockState(at).getBlock().toString()).sorted().toList())));
return Map.of("facilities", list, "goods", goods, "links", links);` }),
});
