import { defineTask, javaTask, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import type { Vec } from "../shared/colony/colony-founding";

/** Where each airship room stands on the sortie hull, in deck coordinates. Doors face the hull. */
export const ROOM_LAYOUT = [
  // Starboard sponson, toward the camera: the two drop pod bays.
  { room: "droppod", x: -5, y: 1, z: 9, rotation: "CLOCKWISE_180" },
  { room: "droppod", x: 5, y: 1, z: 9, rotation: "CLOCKWISE_180" },
  // Port sponson: bomb bay, rescue winch and cargo hold. The winch's drive comes from a motor between the first two.
  { room: "bomb_bay", x: -7, y: 1, z: -9, rotation: "NONE" },
  { room: "winch", x: 1, y: 1, z: -9, rotation: "NONE" },
  { room: "cargo_hold", x: 8, y: 1, z: -9, rotation: "NONE" },
  // The lookout fills the starboard deck ahead of the workshop; the gun deck crowns the forecastle.
  { room: "lookout", x: 14, y: 1, z: 4, rotation: "COUNTERCLOCKWISE_90" },
  { room: "gun_deck", x: 19, y: 3, z: 0, rotation: "CLOCKWISE_90" },
];

export type Rooms = {
  building: string;
  stations: Record<string, { local: number[]; world: number[]; facility: string }[]>;
};

/** Fit the rooms after assembly and file them as one completed building, so each station becomes a facility. */
export function stageRooms(server: MinecraftServer, colony: string, origin: Vec, structure: string) {
  return server.run(ROOMS, { colony, structure, origin: [origin.x, origin.y, origin.z], layout: ROOM_LAYOUT });
}

/** Every station of the rooms building, with its facility id and current world position. */
export function stations(server: MinecraftServer, colony: string, structure: string) {
  return server.run(STATIONS, { colony, structure });
}

export const ROOMS = defineTask<Record<string, unknown>, Rooms>({
  name: "folkways.promo.sky-rooms", side: "server", timeoutMs: 30_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.Building",
      "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.build.Marks",
      "io.github.izakyl.folkways.core.build.draft.Chosen",
      "io.github.izakyl.folkways.core.build.draft.Patterns",
      "io.github.izakyl.folkways.core.build.ship.ShipAssemblies",
      "io.github.izakyl.folkways.core.build.ship.ShipAssembly",
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "io.github.izakyl.folkways.core.world.api.WorldSpaces",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.nbt.CompoundTag",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.level.block.Block",
      "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.level.block.Rotation",
      "net.minecraft.world.level.block.state.BlockState",
      "net.minecraft.world.level.block.state.properties.BlockStateProperties",
      "net.minecraft.world.phys.Vec3",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var ship = WorldSpaces.frame(level, UUID.fromString(args.string("structure"))).orElseThrow();
var coords = args.list("origin");
var world = new BlockPos(((Number) coords.get(0)).intValue(), ((Number) coords.get(1)).intValue(),
    ((Number) coords.get(2)).intValue());
var origin = BlockPos.containing(ship.toLocal(Vec3.atCenterOf(world)));
java.util.function.Function<BlockPos, BlockPos> at = local -> ship.storage(origin.offset(local));
java.util.function.BiConsumer<BlockPos, BlockState> put = (local, state) -> level.setBlock(at.apply(local), state, 3);

// Sponsons along both sides between the rotors, on dark timber braces.
for (int side : new int[] {-1, 1}) {
    for (int x = -10; x <= 10; x++) {
        for (int z = 9; z <= 17; z++) {
            boolean rim = z == 17 || Math.abs(x) == 10;
            var block = rim ? Blocks.STRIPPED_DARK_OAK_WOOD : Math.floorMod(x, 4) == 0 ? Blocks.DARK_OAK_PLANKS
                : Blocks.SPRUCE_PLANKS;
            put.accept(new BlockPos(x, 0, side * z), block.defaultBlockState());
            if (rim) put.accept(new BlockPos(x, 1, side * z), Blocks.DARK_OAK_FENCE.defaultBlockState());
            if (Math.abs(x) == 10 || Math.floorMod(x, 5) == 0) {
                for (int y = -1; y >= -2 && z < 9 + 3 + y; y--) {
                    put.accept(new BlockPos(x, y, side * z), Blocks.STRIPPED_DARK_OAK_WOOD.defaultBlockState());
                }
            }
        }
        // Open the rail onto the sponson.
        put.accept(new BlockPos(x, 1, side * 8), Blocks.AIR.defaultBlockState());
    }
    put.accept(new BlockPos(-10, 2, side * 17), Blocks.LANTERN.defaultBlockState());
    put.accept(new BlockPos(10, 2, side * 17), Blocks.LANTERN.defaultBlockState());
}
// The forecastle's sculpture gives way to the gun deck, and the bow ornaments and bowsprit ahead of the muzzle
// go too, or the first shell would strike the ship's own figurehead.
for (int x = 19; x <= 37; x++) for (int y = 1; y <= 12; y++) for (int z = -4; z <= 4; z++) {
    if (x <= 25 ? y < 3 && (x < 25 || Math.abs(z) > 2) : x > 36 && Math.abs(z) > 2 || y < 3 && Math.abs(z) > 2) continue;
    var cell = new BlockPos(x, y, z);
    var state = level.getBlockState(at.apply(cell));
    if (!state.isAir() && !state.is(Blocks.SPRUCE_FENCE)) level.setBlock(at.apply(cell), Blocks.AIR.defaultBlockState(), 2);
}

var logic = new ShipAssemblies();
var marks = new HashMap<String, List<BlockPos>>();
var cells = new ArrayList<BlockPos>();
var placed = new ArrayList<Object>();
for (var raw : args.list("layout")) {
    var spec = (Map<?, ?>) raw;
    var id = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "ship_" + spec.get("room"));
    var knobs = Chosen.defaults(Patterns.find(id).orElseThrow().knobs()).save();
    var rotation = Rotation.valueOf((String) spec.get("rotation"));
    var base = new BlockPos(((Number) spec.get("x")).intValue(), ((Number) spec.get("y")).intValue(),
        ((Number) spec.get("z")).intValue());
    var room = new ShipAssembly.Room(UUID.randomUUID(), id, knobs, BlockPos.ZERO, rotation);
    var geometry = logic.geometry(room);
    var redstone = new ArrayList<BlockPos>();
    for (var entry : geometry.cells().entrySet()) {
        var local = base.offset(entry.getKey());
        var state = entry.getValue().state();
        if (state.is(Blocks.REDSTONE_BLOCK)) {
            redstone.add(local);
            continue;
        }
        level.setBlock(at.apply(local), state, 2);
        cells.add(ship.local(at.apply(local)));
        for (var label : entry.getValue().source().labels()) {
            marks.computeIfAbsent("label:" + label, key -> new ArrayList<>()).add(ship.local(at.apply(local)));
        }
    }
    for (var entry : geometry.cells().keySet()) {
        var pos = at.apply(base.offset(entry));
        var state = level.getBlockState(pos);
        var shaped = Block.updateFromNeighbourShapes(state, level, pos);
        if (shaped != state) level.setBlock(pos, shaped, 2);
    }
    // The gun deck assembles its mount once the cannon stands, as the printer does.
    // Raw cells never link the cannon's blocks into one barrel, so each is placed again first.
    for (var entry : geometry.cells().keySet()) {
        var pos = at.apply(base.offset(entry));
        if (level.getBlockState(pos).getBlock() instanceof rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock) {
            rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock.onPlace(level, pos);
        }
    }
    for (var local : redstone) {
        level.setBlock(at.apply(local), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        cells.add(ship.local(at.apply(local)));
    }
    placed.add(Map.of("room", spec.get("room"), "bounds", geometry.bounds().moved(base.getX(), base.getY(), base.getZ()).toString()));
}

// A creative motor drives the winch's shaft from the gap beside the bomb bay.
var drive = marks.getOrDefault("label:drive", List.of());
for (var local : drive) {
    var storage = ship.storage(local);
    var motor = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"));
    level.setBlock(storage.west(), motor.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST), 3);
    var entity = (com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity) level.getBlockEntity(storage.west());
    entity.generatedSpeed.setValue(64);
}

var anchor = marks.get("label:gun_deck").getFirst();
var building = new Building(UUID.randomUUID(), "blueprint:sky_rooms", new CompoundTag(), "云帆号战舱",
    WorldPos.of(level, ship.storage(anchor)), Direction.EAST, cells, new Marks(new HashMap<>(marks)), level.getGameTime());
Buildings.completed(colony, building);
return Map.of("building", building.id().toString(), "placed", placed,
    "labels", marks.keySet().stream().sorted().toList());
`,
  }),
});

export const STATIONS = defineTask<{ colony: string; structure: string }, Rooms["stations"]>({
  name: "folkways.promo.sky-stations", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.world.api.WorldSpaces",
      "net.minecraft.world.phys.Vec3",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var ship = WorldSpaces.frame(level, UUID.fromString(args.string("structure"))).orElseThrow();
var building = Buildings.all(colony).stream().filter(b -> b.source().equals("blueprint:sky_rooms")).findFirst().orElseThrow();
var out = new LinkedHashMap<String, Object>();
for (var label : List.of("gun_deck", "bomb_bay", "winch", "drop_pod_launcher", "cargo_hold", "lookout")) {
    var list = new ArrayList<Object>();
    for (var cell : building.marks().cells().getOrDefault("label:" + label, List.of())) {
        var w = ship.toWorld(Vec3.atCenterOf(cell));
        var facility = UUID.nameUUIDFromBytes((building.id() + "/signal/" + cell.asLong())
            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        list.add(Map.of("local", List.of(cell.getX(), cell.getY(), cell.getZ()),
            "world", List.of(w.x, w.y, w.z), "facility", facility.toString()));
    }
    out.put(label, list);
}
return out;
`,
  }),
});

/** Stock the stations as a crew would: pods into the bay racks, rounds into the ready rack, bombs into the racks. */
export function stockRooms(server: MinecraftServer, colony: string, structure: string, ammo: { shot: string; count: number; empty?: boolean }) {
  return server.run(STOCK, { colony, structure, ...ammo });
}

/** Seat a squad of armed residents in the crew pods, filing them as one squad with a carried-supplies kit. */
export function seatSquad(server: MinecraftServer, colony: string, structure: string, player: string, count: number) {
  return server.run(SQUAD, { colony, structure, player, count });
}

export const STOCK = defineTask<Record<string, unknown>, Record<string, unknown>>({
  name: "folkways.promo.sky-stock", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.world.api.WorldSpaces",
      "io.github.izakyl.folkways.vanilla.droppod.DropPodContent",
      "io.github.izakyl.folkways.vanilla.droppod.PodBlock",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.component.DataComponents",
      "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.Container",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
      "net.minecraft.world.item.component.ItemContainerContents",
      "net.minecraft.world.level.block.Blocks",
      "net.neoforged.neoforge.capabilities.Capabilities",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var ship = WorldSpaces.frame(level, UUID.fromString(args.string("structure"))).orElseThrow();
var building = Buildings.all(colony).stream().filter(b -> b.source().equals("blueprint:sky_rooms")).findFirst().orElseThrow();
var cells = building.marks().cells();
var out = new LinkedHashMap<String, Object>();
// Each tube's own rack is the barrel nearest it. The last tube carries the supply pod.
var tubes = new ArrayList<>(cells.get("label:drop_pod_launcher"));
tubes.sort(Comparator.comparingInt(BlockPos::getX));
var racks = new ArrayList<Object>();
for (int i = 0; i < tubes.size(); i++) {
    var tube = ship.storage(tubes.get(i));
    BlockPos rack = null;
    for (var near : BlockPos.betweenClosed(tube.offset(-2, -1, -2), tube.offset(2, 3, 2))) {
        if (level.getBlockState(near).is(Blocks.BARREL) && (rack == null || near.distSqr(tube) < rack.distSqr(tube))) {
            rack = near.immutable();
        }
    }
    ItemStack pod;
    if (i < tubes.size() - 1) {
        pod = DropPodContent.stack(PodBlock.Kind.CREW, "");
    } else {
        pod = DropPodContent.stack(PodBlock.Kind.SUPPLY, "");
        // A second supply pod lands empty, as the crate the squad fills from the camp's chests.
        if (Boolean.TRUE.equals(args.value("empty"))) {
            ((Container) level.getBlockEntity(rack)).setItem(0, pod);
            racks.add(List.of(rack.getX(), rack.getY(), rack.getZ()));
            continue;
        }
        pod.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(
            new ItemStack(Items.BREAD, 32), new ItemStack(Items.COOKED_BEEF, 24), new ItemStack(Items.ARROW, 64),
            new ItemStack(Items.GOLDEN_APPLE, 3))));
    }
    ((Container) level.getBlockEntity(rack)).setItem(0, pod);
    racks.add(List.of(rack.getX(), rack.getY(), rack.getZ()));
}
out.put("racks", racks);
var shot = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(args.string("shot"))));
// High explosive shells take an impact fuze in their fuze slot.
var fuze = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse("createbigcannons:fuze"));
if (fuze != null && args.string("shot").endsWith("he_shell")) {
    shot.set((net.minecraft.core.component.DataComponentType<ItemContainerContents>) fuze, ItemContainerContents.fromItems(List.of(
        new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("createbigcannons:impact_fuze"))))));
}
var charge = BuiltInRegistries.ITEM.get(ResourceLocation.parse("createbigcannons:powder_charge"));
for (var director : cells.getOrDefault("label:gun_deck", List.of())) {
    var at = ship.storage(director);
    for (var near : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 0, 1))) {
        if (!level.getBlockState(near).is(Blocks.BARREL)) continue;
        var rack = (Container) level.getBlockEntity(near);
        int count = (int) args.integer("count");
        for (int i = 0; i < count; i++) {
            rack.setItem(2 * i, shot.copy());
            rack.setItem(2 * i + 1, new ItemStack(charge));
        }
        out.put("ready_rack", List.of(near.getX(), near.getY(), near.getZ()));
    }
}
int bombs = 0;
for (var rack : cells.getOrDefault("label:bomb_bay", List.of())) {
    var items = level.getCapability(Capabilities.ItemHandler.BLOCK, ship.storage(rack), null);
    if (items != null && items.insertItem(0, new ItemStack(Items.TNT, 4), false).isEmpty()) bombs += 4;
}
out.put("bombs", bombs);
return out;
`,
  }),
});

export const SQUAD = defineTask<Record<string, unknown>, Record<string, unknown>>({
  name: "folkways.promo.sky-squad", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.colony.api.Claimed",
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.combat.api.Vehicles",
      "io.github.izakyl.folkways.core.command.combat.group.UnitGroups",
      "io.github.izakyl.folkways.core.equipment.api.EquipmentProfile",
      "io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles",
      "io.github.izakyl.folkways.core.item.api.ItemSpec",
      "io.github.izakyl.folkways.core.world.api.WorldSpaces",
      "io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity",
      "io.github.izakyl.folkways.vanilla.person.PersonBody",
      "io.github.izakyl.folkways.vanilla.person.PersonContent",
      "io.github.izakyl.folkways.vanilla.person.ResidentEntity",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.entity.EquipmentSlot",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var ship = WorldSpaces.frame(level, UUID.fromString(args.string("structure"))).orElseThrow();
var building = Buildings.all(colony).stream().filter(b -> b.source().equals("blueprint:sky_rooms")).findFirst().orElseThrow();
var tubes = new ArrayList<>(building.marks().cells().get("label:drop_pod_launcher"));
tubes.sort(Comparator.comparingInt(BlockPos::getX));
var riders = new ArrayList<ResidentEntity>();
var pods = new ArrayList<Object>();
int count = (int) args.integer("count");
ItemStack[] arms = {new ItemStack(Items.IRON_SWORD), new ItemStack(Items.BOW), new ItemStack(Items.IRON_AXE)};
for (int i = 0; i < count; i++) {
    var gate = (LauncherBlockEntity) level.getBlockEntity(ship.storage(tubes.get(i)));
    var pod = gate.pod().orElseThrow(() -> new IllegalStateException("Tube not reloaded"));
    var body = PersonBody.RESIDENT.get().create(level);
    body.setPos(pod.position());
    if (!level.addFreshEntity(body)) throw new IllegalStateException("Resident spawn failed");
    colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
    body.joinColony(colony.id());
    colony.entered(body);
    body.setItemSlot(EquipmentSlot.MAINHAND, arms[i % arms.length].copy());
    body.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
    body.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
    if (i == 1) body.pack().setItem(0, new ItemStack(Items.ARROW, 6));
    var result = Vehicles.of(pod).orElseThrow().boardAvailable(pod, colony, List.of(body));
    if (!result.accepted()) throw new IllegalStateException(result.key());
    riders.add(body);
    pods.add(pod.getUUID().toString());
}
var groups = UnitGroups.of(colony);
var squad = groups.stopSelection(List.copyOf(riders));
// Rations and arrows they will fetch for themselves from the nearest store once on the ground.
var profiles = EquipmentProfiles.of(colony);
var kit = profiles.create("突击小队");
kit = profiles.add(kit.id(), EquipmentProfile.Entry.carried(ItemSpec.of(Items.BREAD), 16, 8));
kit = profiles.add(kit.id(), EquipmentProfile.Entry.carried(ItemSpec.of(Items.ARROW), 32, 16));
profiles.assign(riders.stream().map(ResidentEntity::id).toList(), Optional.of(kit.id()));
return Map.of("squad", squad.id().toString(), "riders", riders.stream().map(r -> r.getUUID().toString()).toList(),
    "pods", pods);
`,
  }),
});
